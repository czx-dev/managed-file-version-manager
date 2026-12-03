package com.example.jenkins.managedfile.util;

import jenkins.model.Jenkins;
import org.jenkinsci.lib.configprovider.model.Config;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;

/**
 * Clones a {@link Config} while preserving its exact concrete class.
 *
 * <p>Why this exists: {@code Config.getProvider()} resolves the owning
 * provider via {@code Jenkins.get().getDescriptorOrDie(getClass())} — by the
 * concrete Java class, not by the {@code providerId} field. A copy built as
 * a generic Config subclass therefore has no descriptor, and Config File
 * Provider's edit page fails with "class ... is missing its descriptor" as
 * soon as {@code doEditConfig} calls {@code config.getProvider()}.</p>
 *
 * <p>Round-tripping through Jenkins' own XStream keeps the same concrete
 * class AND all provider-specific state (credential mappings, replace-all
 * flags, ...), which constructor-guessing cannot guarantee: some providers
 * only expose a 6-arg constructor taking a Boolean and a List.</p>
 */
public final class ConfigCloner {

    private ConfigCloner() {
    }

    /** Clone with a new id / name / comment / content, keeping the provider. */
    public static Config withIdentity(Config source, String id, String name,
                                      String comment, String content) throws IOException {
        return clone(source, id, name, comment, content);
    }

    /** Clone with only the content replaced (used by rollback). */
    public static Config withContent(Config source, String content) throws IOException {
        return clone(source, null, null, null, content);
    }

    private static Config clone(Config source, String id, String name,
                                String comment, String content) throws IOException {
        try {
            String xml = Jenkins.XSTREAM2.toXML(source);

            DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
            dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Document doc = dbf.newDocumentBuilder()
                    .parse(new InputSource(new StringReader(xml)));
            Element root = doc.getDocumentElement();

            if (id != null) setChildText(root, "id", id);
            if (name != null) setChildText(root, "name", name);
            if (comment != null) setChildText(root, "comment", comment);
            if (content != null) setChildText(root, "content", content);
            // providerId is deliberately left untouched: the clone must stay
            // with the same provider as the source.

            TransformerFactory tf = TransformerFactory.newInstance();
            tf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            Transformer transformer = tf.newTransformer();
            StringWriter out = new StringWriter();
            transformer.transform(new DOMSource(doc), new StreamResult(out));

            Config copy = (Config) Jenkins.XSTREAM2.fromXML(out.toString());
            copy.setProviderId(source.getProviderId());
            return copy;
        } catch (Exception e) {
            throw new IOException("Cannot clone config " + source.getClass().getName()
                    + " (providerId=" + source.getProviderId() + "): " + e, e);
        }
    }

    /** Set the text of a direct child element, creating it when absent. */
    private static void setChildText(Element root, String tag, String value) {
        NodeList children = root.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node n = children.item(i);
            if (n.getNodeType() == Node.ELEMENT_NODE && tag.equals(n.getNodeName())) {
                n.setTextContent(value);
                return;
            }
        }
        // XStream omits null fields; add the element so the clone gets the value.
        Element el = root.getOwnerDocument().createElement(tag);
        el.setTextContent(value);
        root.appendChild(el);
    }
}
