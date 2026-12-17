package ie.setu.badges

import io.github.oshai.kotlinlogging.KotlinLogging
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.io.StringWriter
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

/**
 * Secure XML in, string out.
 *
 * Parsing model output needs doctypes refused and external entities disabled;
 * both the sanitiser and the composer go through here so the hardening lives in
 * one place instead of being repeated (and eventually forgotten) in two.
 */
private val logger = KotlinLogging.logger {}

internal object XmlDocuments {

    @Suppress("TooGenericExceptionCaught") // every parser failure means "not usable markup"
    fun parse(raw: String): Document? = try {
        factory().newDocumentBuilder().parse(InputSource(StringReader(raw)))
    } catch (e: Exception) {
        logger.debug(e) { "Rejected markup that is not parseable" }
        null
    }

    private fun factory() = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isExpandEntityReferences = false
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        setFeature("http://xml.org/sax/features/external-general-entities", false)
        setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
        setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
    }

    fun serialise(root: Element): String {
        val transformer = TransformerFactory.newInstance().apply {
            setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
            setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "")
        }.newTransformer()
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes")
        val writer = StringWriter()
        transformer.transform(DOMSource(root), StreamResult(writer))
        return writer.toString()
    }
}
