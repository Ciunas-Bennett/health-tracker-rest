package ie.setu.e2e

import org.openqa.selenium.By
import org.openqa.selenium.JavascriptExecutor
import org.openqa.selenium.WebDriver
import org.openqa.selenium.WebElement
import org.openqa.selenium.chrome.ChromeDriver
import org.openqa.selenium.chrome.ChromeOptions
import org.openqa.selenium.support.ui.ExpectedConditions
import org.openqa.selenium.support.ui.Select
import org.openqa.selenium.support.ui.WebDriverWait
import java.time.Duration

private const val WAIT_SECONDS = 20L
private const val WINDOW_WIDTH = 1400
private const val WINDOW_HEIGHT = 1000

/**
 * Headless Chrome configured for this project: the deployed API sits behind
 * the college cluster's self-signed ingress certificate, so the browser has
 * to accept insecure certificates for the SPA's XHR calls to reach it.
 *
 * E2E_CHROME_BINARY points the driver at a specific browser (Fedora installs
 * Chromium, not Chrome); without it Selenium Manager finds one itself.
 */
internal fun newDriver(): WebDriver {
    val options = ChromeOptions().apply {
        // the bootstrap navbar collapses below 992px, which would hide the
        // links this suite clicks, so the window is given a desktop width
        addArguments("--headless=new", "--no-sandbox", "--disable-dev-shm-usage")
        addArguments("--window-size=$WINDOW_WIDTH,$WINDOW_HEIGHT")
        setAcceptInsecureCerts(true)
    }
    System.getenv("E2E_CHROME_BINARY")
        ?.takeIf(String::isNotBlank)
        ?.let(options::setBinary)
    return ChromeDriver(options)
}

private fun WebDriver.waiter() = WebDriverWait(this, Duration.ofSeconds(WAIT_SECONDS))

internal fun WebDriver.waitForVisible(by: By, timeout: Duration? = null): WebElement =
    (timeout?.let { WebDriverWait(this, it) } ?: waiter())
        .until(ExpectedConditions.visibilityOfElementLocated(by))

/** Waits until the element is gone, e.g. a form that closes when it submits. */
internal fun WebDriver.waitForInvisible(by: By) {
    waiter().until(ExpectedConditions.invisibilityOfElementLocated(by))
}

internal fun WebDriver.click(by: By) {
    waitForVisible(by).click()
}

/**
 * Types into an empty field. `clear()` is avoided: on this Chromium build it
 * raises InvalidElementStateException for inputs it has not focused yet, and
 * every field this suite fills starts empty.
 */
internal fun WebDriver.type(by: By, text: String) {
    waitForVisible(by).sendKeys(text)
}

internal fun WebDriver.choose(by: By, visibleText: String) {
    Select(waitForVisible(by)).selectByVisibleText(visibleText)
}

/**
 * `datetime-local` inputs reject typed text in most locales, so the value is
 * set the way a script would and the events Vue listens to are dispatched.
 */
internal fun WebDriver.setDateTime(by: By, value: String) {
    val element = waitForVisible(by)
    (this as JavascriptExecutor).executeScript(
        "arguments[0].value = arguments[1];" +
            "arguments[0].dispatchEvent(new Event('input'));" +
            "arguments[0].dispatchEvent(new Event('change'));",
        element,
        value
    )
}

internal fun WebDriver.waitForText(by: By, expected: String) {
    waiter().until(ExpectedConditions.textToBePresentInElementLocated(by, expected))
}

internal fun WebDriver.waitForAttribute(by: By, attribute: String, expected: String) {
    waiter().until(ExpectedConditions.attributeToBe(by, attribute, expected))
}

/** The text inputs on the auth pages carry no id (the label does), only a placeholder. */
internal fun byPlaceholder(text: String): By = By.cssSelector("input[placeholder='$text']")

/** Every page this suite edits has a single form. */
internal fun submitButton(): By = By.cssSelector("form button[type='submit']")

/** The nav renders this only for an authenticated session. */
internal fun signOutButton(): By = By.xpath("//button[normalize-space()='Log Out']")
