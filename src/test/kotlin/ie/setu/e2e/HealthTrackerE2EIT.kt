package ie.setu.e2e

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.openqa.selenium.By
import org.openqa.selenium.WebDriver
import org.openqa.selenium.WebDriverException
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * The journey a new user takes, driven through the real web client: register,
 * log back in with the new credentials, create a goal, log an activity, and
 * watch the progress panel account for it.
 *
 * The UI lives in the health-tracker-web repository, so this suite runs
 * against the deployment rather than against a locally started server:
 * E2E_WEB_URL points it at another build (a local `npm run preview`, say) and
 * E2E_CHROME_BINARY at a specific browser. Every run registers a throwaway
 * user, so it is safe to run repeatedly against the same deployment.
 */
class HealthTrackerE2EIT {

    private val webUrl = (System.getenv("E2E_WEB_URL") ?: DEFAULT_WEB_URL).trimEnd('/')
    private val email = "e2e-${System.currentTimeMillis()}@example.com"
    private val password = "e2e-password-123"
    private var driver: WebDriver? = null

    @AfterEach
    fun closeTheBrowser() {
        driver?.quit()
        driver = null
    }

    @Test
    fun `a new user can register, log back in, create a goal, log an activity and see progress`() {
        val browser = newDriver()
        driver = browser

        try {
            registerNewUser(browser)
            logBackIn(browser)
            val goalId = createGoal(browser)
            logActivity(browser)
            assertProgressReflectsTheActivity(browser, goalId)
        } catch (failure: WebDriverException) {
            captureFailure(browser)
            throw failure
        }
    }

    /**
     * A failing browser test is hard to diagnose from a timeout alone, so the
     * page's visible text and the URL are written next to the reports.
     */
    private fun captureFailure(browser: WebDriver) {
        val snapshot = java.io.File("target/e2e-failure.txt")
        snapshot.writeText(
            "url: ${browser.currentUrl}\n\n" + browser.findElement(By.tagName("body")).text
        )
    }

    /**
     * The badge feature end to end: three consecutive days earn the first
     * milestone, and the badges page has to render it. Generation runs in the
     * background and takes the model up to ~30s on a cold CPU, hence the
     * longer wait (a locally started API falls back to the template at once).
     */
    @Test
    fun `three days in a row earn a badge that the badges page renders`() {
        val browser = newDriver()
        driver = browser

        try {
            registerNewUser(browser)
            logActivitiesForStreak(browser)
            browser.click(By.linkText("Badges"))

            waitForBadgeArtwork(browser)
            browser.waitForText(By.tagName("body"), "-day streak")
        } catch (failure: WebDriverException) {
            captureFailure(browser)
            throw failure
        }
    }

    /**
     * Generation is asynchronous, and the page shows the badges that exist when
     * it loads, so the journey reloads until one appears rather than pretending
     * a single load can see it.
     */
    private fun waitForBadgeArtwork(browser: WebDriver) {
        val deadline = System.currentTimeMillis() + BADGE_TIMEOUT.toMillis()
        while (System.currentTimeMillis() < deadline) {
            browser.navigate().refresh()
            // refresh() returns before the SPA has mounted or fetched, so the
            // page gets time to settle before the check decides to try again
            Thread.sleep(REFRESH_MILLIS)
            if (browser.findElements(By.cssSelector(".badge-art svg")).isNotEmpty()) {
                return
            }
        }
        throw AssertionError("no badge artwork appeared within $BADGE_TIMEOUT")
    }

    /** One activity on each of the last three days, which is the first milestone. */
    private fun logActivitiesForStreak(browser: WebDriver) {
        browser.click(By.linkText("Activities"))
        repeat(STREAK_DAYS) { daysAgo ->
            browser.click(By.xpath("//button[@aria-label='Log activity']"))
            browser.type(By.id("new-activity-description"), ACTIVITY_DESCRIPTION)
            browser.setDateTime(
                By.id("new-activity-started"),
                asDateTimeInput(LocalDateTime.now().minusDays(daysAgo.toLong()))
            )
            browser.type(By.id("new-activity-duration"), ACTIVITY_MINUTES)
            browser.type(By.id("new-activity-calories"), ACTIVITY_CALORIES)
            browser.click(submitButton())
            browser.waitForInvisible(By.id("new-activity-description"))
        }
    }

    /** Registering signs the new user in, which the navigation confirms. */
    private fun registerNewUser(browser: WebDriver) {
        browser.get("$webUrl/login")
        browser.click(By.linkText("Register"))

        browser.type(byPlaceholder(NAME_PLACEHOLDER), "End To End")
        browser.type(byPlaceholder(EMAIL_PLACEHOLDER), email)
        browser.type(byPlaceholder(NEW_PASSWORD_PLACEHOLDER), password)
        browser.click(submitButton())

        browser.waitForVisible(signOutButton())
    }

    /** The account claimed a moment ago has to work through the login form too. */
    private fun logBackIn(browser: WebDriver) {
        browser.click(signOutButton())
        browser.get("$webUrl/login")

        browser.type(byPlaceholder(EMAIL_PLACEHOLDER), email)
        browser.type(byPlaceholder(PASSWORD_PLACEHOLDER), password)
        browser.click(submitButton())

        browser.waitForVisible(By.xpath("//span[contains(., 'Hi, End To End')]"))
    }

    /** @return the id of the created goal, taken from the link the list renders. */
    private fun createGoal(browser: WebDriver): String {
        browser.click(By.linkText("Goals"))
        browser.click(By.xpath("//button[@aria-label='Add goal']"))
        browser.choose(By.id("new-goal-measure"), DURATION_MEASURE)
        browser.type(By.id("new-goal-target"), DURATION_TARGET)

        val now = LocalDateTime.now()
        browser.setDateTime(By.id("new-goal-start"), asDateTimeInput(now.minusDays(1)))
        browser.setDateTime(By.id("new-goal-end"), asDateTimeInput(now.plusDays(7)))
        browser.click(submitButton())

        val goalLink = browser.waitForVisible(By.cssSelector(".list-group-item a"))
        val href = requireNotNull(goalLink.getAttribute("href")) { "the goal link carries no href" }
        return href.trimEnd('/').substringAfterLast('/')
    }

    private fun logActivity(browser: WebDriver) {
        browser.click(By.linkText("Activities"))
        browser.click(By.xpath("//button[@aria-label='Log activity']"))

        browser.type(By.id("new-activity-description"), ACTIVITY_DESCRIPTION)
        browser.setDateTime(By.id("new-activity-started"), asDateTimeInput(LocalDateTime.now()))
        browser.type(By.id("new-activity-duration"), ACTIVITY_MINUTES)
        browser.type(By.id("new-activity-calories"), ACTIVITY_CALORIES)
        browser.click(submitButton())

        browser.waitForText(By.cssSelector(".list-group"), ACTIVITY_DESCRIPTION)
    }

    /**
     * 60 minutes against a 300-minute goal started yesterday is 20%. The goal
     * is opened through the application's own links rather than by URL: a
     * reload would hide a panel that only refreshed on page load.
     */
    private fun assertProgressReflectsTheActivity(browser: WebDriver, goalId: String) {
        browser.click(By.linkText("Goals"))
        browser.click(By.cssSelector(".list-group-item a[href$='/$goalId']"))

        // the accessible value sits on the progress wrapper, not the filled bar
        browser.waitForAttribute(By.cssSelector(PROGRESS_BAR), "aria-valuenow", EXPECTED_PERCENT)
        browser.waitForText(By.tagName("body"), "$ACHIEVED_MINUTES of $DURATION_TARGET achieved")

        val shown = browser.waitForVisible(By.cssSelector(PROGRESS_BAR)).getAttribute("aria-valuenow")
        assertEquals(EXPECTED_PERCENT, shown)
    }

    private companion object {
        const val DEFAULT_WEB_URL = "https://ciunas-bennett.github.io/health-tracker-web"
        const val NAME_PLACEHOLDER = "Name"
        const val EMAIL_PLACEHOLDER = "Email"
        const val PASSWORD_PLACEHOLDER = "Password"
        const val NEW_PASSWORD_PLACEHOLDER = "At least 8 characters"
        const val DURATION_MEASURE = "Duration (minutes)"
        const val DURATION_TARGET = "300"
        const val ACTIVITY_DESCRIPTION = "End to end run"
        const val ACTIVITY_MINUTES = "60"
        const val ACTIVITY_CALORIES = "200"
        const val ACHIEVED_MINUTES = "60"
        const val EXPECTED_PERCENT = "20"
        const val STREAK_DAYS = 3
        val BADGE_TIMEOUT: Duration = Duration.ofSeconds(60)
        const val REFRESH_MILLIS = 1000L
        const val PROGRESS_BAR = ".progress[role='progressbar']"

        /** The format a `datetime-local` input holds, to the minute. */
        fun asDateTimeInput(at: LocalDateTime): String =
            at.withSecond(0).withNano(0).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))
    }
}
