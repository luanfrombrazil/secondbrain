package io.github.luanfrombrazil.secondbrain.reader;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The text of an EPUB, read for the reader: its chapters in the order of the spine, each one a
 * list of headings and paragraphs. Pictures, tables and styles are left out; the reader sets
 * the text in its own page style (D-86).
 */
public final class EpubBook {

    /** One block of text. A heading has a level from 1 to 6; a paragraph has level 0. */
    public record Block(int level, String text) {
        public boolean heading() {
            return level > 0;
        }
    }

    public record Chapter(String title, List<Block> blocks) {
    }

    private static final Set<String> HEADINGS = Set.of("h1", "h2", "h3", "h4", "h5", "h6");
    private static final Set<String> PARAGRAPHS = Set.of("p", "li", "blockquote", "pre", "dd", "dt", "figcaption", "td");

    private EpubBook() {
    }

    public static List<Chapter> read(Path file) throws IOException {
        try (ZipFile zip = new ZipFile(file.toFile())) {
            Document container = xml(zip, "META-INF/container.xml");
            Element rootfile = (Element) container.getElementsByTagNameNS("*", "rootfile").item(0);
            String opfPath = rootfile.getAttribute("full-path");
            Document opf = xml(zip, opfPath);
            Map<String, String> manifest = new HashMap<>();
            NodeList items = opf.getElementsByTagNameNS("*", "item");
            for (int i = 0; i < items.getLength(); i++) {
                Element item = (Element) items.item(i);
                manifest.put(item.getAttribute("id"), item.getAttribute("href"));
            }
            Map<String, String> titles = navTitles(zip, opf, opfPath, manifest);
            List<Chapter> chapters = new ArrayList<>();
            NodeList spine = opf.getElementsByTagNameNS("*", "itemref");
            for (int i = 0; i < spine.getLength(); i++) {
                String href = manifest.get(((Element) spine.item(i)).getAttribute("idref"));
                if (href == null) {
                    continue;
                }
                String path = resolve(opfPath, href);
                List<Block> blocks = new ArrayList<>();
                try {
                    Document page = xml(zip, path);
                    NodeList bodies = page.getElementsByTagNameNS("*", "body");
                    if (bodies.getLength() > 0) {
                        collect(bodies.item(0), blocks);
                    }
                } catch (IOException broken) {
                    continue;
                }
                if (blocks.isEmpty()) {
                    continue;
                }
                String title = titles.get(path);
                if (title == null) {
                    title = blocks.stream().filter(Block::heading).map(Block::text).findFirst()
                            .orElse("Capítulo " + (chapters.size() + 1));
                }
                chapters.add(new Chapter(title, blocks));
            }
            return chapters;
        }
    }

    /** Elements that end the paragraph being gathered: what comes after them starts a new one. */
    private static final Set<String> BLOCKS = Set.of("div", "section", "article", "header", "footer", "aside", "nav",
            "main", "figure", "ul", "ol", "dl", "table", "thead", "tbody", "tfoot", "tr", "hr", "body", "center");

    /** The headings and paragraphs of a page of XHTML, for tests. */
    static List<Block> blocks(String xhtml) throws IOException {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setExpandEntityReferences(false);
            Document page = factory.newDocumentBuilder().parse(
                    new java.io.ByteArrayInputStream(xhtml.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            List<Block> blocks = new ArrayList<>();
            NodeList bodies = page.getElementsByTagNameNS("*", "body");
            if (bodies.getLength() > 0) {
                collect(bodies.item(0), blocks);
            }
            return blocks;
        } catch (javax.xml.parsers.ParserConfigurationException | org.xml.sax.SAXException e) {
            throw new IOException(e);
        }
    }

    /**
     * The headings and paragraphs, in order. Text and inline elements (a link, an italic, a span)
     * are gathered into one paragraph, which only ends where a block starts (a paragraph, a div,
     * a heading, a list item) or at two line breaks in a row. A block with blocks inside is split into them.
     */
    private static void collect(Node node, List<Block> into) {
        StringBuilder paragraph = new StringBuilder();
        boolean afterBreak = false;
        for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getNodeType() == Node.TEXT_NODE || child.getNodeType() == Node.CDATA_SECTION_NODE) {
                String text = child.getTextContent();
                paragraph.append(text);
                if (!text.isBlank()) {
                    afterBreak = false;
                }
                continue;
            }
            if (child.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            String name = nameOf(child);
            if (name.equals("script") || name.equals("style")) {
                continue;
            }
            if (name.equals("br")) {
                if (afterBreak) {
                    flush(paragraph, into);
                    afterBreak = false;
                } else {
                    paragraph.append(' ');
                    afterBreak = true;
                }
                continue;
            }
            afterBreak = false;
            if (HEADINGS.contains(name)) {
                flush(paragraph, into);
                String text = clean(child.getTextContent());
                if (!text.isEmpty()) {
                    into.add(new Block(name.charAt(1) - '0', text));
                }
            } else if (PARAGRAPHS.contains(name) || BLOCKS.contains(name) || hasBlocks(child)) {
                flush(paragraph, into);
                collect(child, into);
            } else {
                // An inline element: its text joins the paragraph, with the spaces around it as written.
                paragraph.append(child.getTextContent());
            }
        }
        flush(paragraph, into);
    }

    private static void flush(StringBuilder paragraph, List<Block> into) {
        String text = clean(paragraph.toString());
        if (!text.isEmpty()) {
            into.add(new Block(0, text));
        }
        paragraph.setLength(0);
    }

    private static String nameOf(Node node) {
        return (node.getLocalName() == null ? node.getNodeName() : node.getLocalName()).toLowerCase(java.util.Locale.ROOT);
    }

    private static boolean hasBlocks(Node node) {
        for (Node child = node.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child.getNodeType() == Node.ELEMENT_NODE) {
                String name = nameOf(child);
                if (HEADINGS.contains(name) || PARAGRAPHS.contains(name) || BLOCKS.contains(name) || hasBlocks(child)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The titles of the table of contents, by the file they point at (EPUB 3 nav, or EPUB 2 NCX). */
    private static Map<String, String> navTitles(ZipFile zip, Document opf, String opfPath, Map<String, String> manifest) {
        Map<String, String> titles = new HashMap<>();
        NodeList items = opf.getElementsByTagNameNS("*", "item");
        for (int i = 0; i < items.getLength(); i++) {
            Element item = (Element) items.item(i);
            boolean nav = item.getAttribute("properties").contains("nav");
            boolean ncx = "application/x-dtbncx+xml".equals(item.getAttribute("media-type"));
            if (!nav && !ncx) {
                continue;
            }
            String path = resolve(opfPath, item.getAttribute("href"));
            try {
                Document toc = xml(zip, path);
                if (ncx) {
                    NodeList points = toc.getElementsByTagNameNS("*", "navPoint");
                    for (int p = 0; p < points.getLength(); p++) {
                        Element point = (Element) points.item(p);
                        Element label = (Element) point.getElementsByTagNameNS("*", "text").item(0);
                        Element content = (Element) point.getElementsByTagNameNS("*", "content").item(0);
                        if (label != null && content != null) {
                            titles.putIfAbsent(withoutAnchor(resolve(path, content.getAttribute("src"))), clean(label.getTextContent()));
                        }
                    }
                } else {
                    NodeList links = toc.getElementsByTagNameNS("*", "a");
                    for (int p = 0; p < links.getLength(); p++) {
                        Element link = (Element) links.item(p);
                        titles.putIfAbsent(withoutAnchor(resolve(path, link.getAttribute("href"))), clean(link.getTextContent()));
                    }
                }
            } catch (IOException | RuntimeException ignored) {
                // a book without a usable table of contents takes the titles from its headings
            }
        }
        return titles;
    }

    private static String withoutAnchor(String path) {
        int hash = path.indexOf('#');
        return hash < 0 ? path : path.substring(0, hash);
    }

    /** A path inside the zip, relative to the file that mentions it. */
    static String resolve(String from, String href) {
        int slash = from.lastIndexOf('/');
        String base = slash < 0 ? "" : from.substring(0, slash + 1);
        String target = java.net.URLDecoder.decode(href.replace("+", "%2B"), java.nio.charset.StandardCharsets.UTF_8);
        java.util.Deque<String> parts = new java.util.ArrayDeque<>();
        for (String part : (base + target).split("/")) {
            if (part.equals("..")) {
                parts.pollLast();
            } else if (!part.isEmpty() && !part.equals(".")) {
                parts.addLast(part);
            }
        }
        return String.join("/", parts);
    }

    private static String clean(String text) {
        return text == null ? "" : text.replace(' ', ' ').replaceAll("\\s+", " ").strip();
    }

    private static Document xml(ZipFile zip, String name) throws IOException {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null) {
            throw new IOException("Missing entry in EPUB: " + name);
        }
        try (InputStream in = zip.getInputStream(entry)) {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setExpandEntityReferences(false);
            return factory.newDocumentBuilder().parse(in);
        } catch (javax.xml.parsers.ParserConfigurationException | org.xml.sax.SAXException e) {
            throw new IOException(e);
        }
    }
}
