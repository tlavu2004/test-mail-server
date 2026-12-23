import java.nio.file.Path;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.w3c.dom.Node;

final class ReleaseVersionCheck {
    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            throw new IllegalArgumentException("Usage: ReleaseVersionCheck.java <pom.xml> <release-tag>");
        }

        String version = readProjectVersion(Path.of(args[0]));
        String tag = args[1];
        if (!version.matches("[0-9]+\\.[0-9]+\\.[0-9]+") || !tag.equals("v" + version)) {
            System.err.printf("Release tag '%s' must match a stable project version (found '%s').%n", tag, version);
            System.exit(1);
        }
        System.out.printf("Release tag '%s' matches project version '%s'.%n", tag, version);
    }

    private static String readProjectVersion(Path pom) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");

        Element project = factory.newDocumentBuilder().parse(pom.toFile()).getDocumentElement();
        if (!"project".equals(project.getLocalName())) {
            throw new IllegalArgumentException("Expected a Maven project POM");
        }
        for (Node child = project.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element element && "version".equals(element.getLocalName())) {
                return element.getTextContent().trim();
            }
        }
        throw new IllegalArgumentException("Missing project version in " + pom);
    }
}
