package fr.dotation.suivi;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Lecture / modification ciblée d'un classeur .xlsx (archive ZIP).
 * Seules les cellules modifiées changent : mise en forme, listes déroulantes,
 * formules et mise en forme conditionnelle du tableau restent intactes.
 */
public class XlsxBook {
    static final String NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    static final String NS_R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

    public static class Cell {
        public boolean numeric = false;
        public double num = 0;
        public String text = "";
    }

    private static class SheetDoc {
        Document doc;
        Element sheetData;
        Map<Integer, Element> rows;
    }

    private final LinkedHashMap<String, byte[]> parts = new LinkedHashMap<String, byte[]>();
    private final Map<String, String> sheetPaths = new LinkedHashMap<String, String>();
    private final List<String> shared = new ArrayList<String>();
    private final Map<String, SheetDoc> sheets = new HashMap<String, SheetDoc>();
    private final Set<String> dirty = new HashSet<String>();
    private byte[] original;

    // ------------------------------------------------------------------ lecture

    public static XlsxBook read(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        return readBytes(bos.toByteArray());
    }

    public static XlsxBook readBytes(byte[] data) throws Exception {
        XlsxBook b = new XlsxBook();
        b.original = data;
        ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(data));
        ZipEntry e;
        byte[] buf = new byte[16384];
        while ((e = zin.getNextEntry()) != null) {
            if (e.isDirectory()) continue;
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            int n;
            while ((n = zin.read(buf)) > 0) bos.write(buf, 0, n);
            b.parts.put(e.getName(), bos.toByteArray());
        }
        zin.close();
        if (!b.parts.containsKey("xl/workbook.xml")) throw new Exception("Ce fichier n'est pas un classeur .xlsx valide.");
        b.parseWorkbook();
        b.parseShared();
        return b;
    }

    public byte[] originalBytes() {
        return original;
    }

    private static Document parse(byte[] xml) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        return f.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
    }

    private void parseWorkbook() throws Exception {
        Document wb = parse(parts.get("xl/workbook.xml"));
        Map<String, String> rels = new HashMap<String, String>();
        byte[] relBytes = parts.get("xl/_rels/workbook.xml.rels");
        if (relBytes != null) {
            NodeList rl = parse(relBytes).getElementsByTagNameNS("*", "Relationship");
            for (int i = 0; i < rl.getLength(); i++) {
                Element r = (Element) rl.item(i);
                rels.put(r.getAttribute("Id"), r.getAttribute("Target"));
            }
        }
        NodeList sl = wb.getElementsByTagNameNS(NS, "sheet");
        for (int i = 0; i < sl.getLength(); i++) {
            Element s = (Element) sl.item(i);
            String name = s.getAttribute("name");
            String rid = s.getAttributeNS(NS_R, "id");
            String target = rels.get(rid);
            if (target == null) continue;
            String path = target.startsWith("/") ? target.substring(1) : "xl/" + target;
            sheetPaths.put(name, path);
        }
    }

    private void parseShared() throws Exception {
        byte[] b = parts.get("xl/sharedStrings.xml");
        if (b == null) return;
        NodeList si = parse(b).getElementsByTagNameNS(NS, "si");
        for (int i = 0; i < si.getLength(); i++) shared.add(collectText((Element) si.item(i)));
    }

    /** Concatène les <t> d'un <si> ou <is> (hors annotations phonétiques). */
    private static String collectText(Element parent) {
        StringBuilder sb = new StringBuilder();
        for (Node c = parent.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (!(c instanceof Element)) continue;
            String ln = c.getLocalName();
            if ("t".equals(ln)) sb.append(c.getTextContent());
            else if ("r".equals(ln)) sb.append(collectText((Element) c));
        }
        return sb.toString();
    }

    public boolean hasSheet(String name) {
        return sheetPaths.containsKey(name);
    }

    private SheetDoc sheet(String name) throws Exception {
        SheetDoc sd = sheets.get(name);
        if (sd != null) return sd;
        String path = sheetPaths.get(name);
        if (path == null) throw new Exception("Onglet introuvable : " + name);
        sd = new SheetDoc();
        sd.doc = parse(parts.get(path));
        sd.sheetData = (Element) sd.doc.getElementsByTagNameNS(NS, "sheetData").item(0);
        sd.rows = new HashMap<Integer, Element>();
        for (Node c = sd.sheetData.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (c instanceof Element && "row".equals(c.getLocalName())) {
                String r = ((Element) c).getAttribute("r");
                if (!r.isEmpty()) sd.rows.put(Integer.parseInt(r), (Element) c);
            }
        }
        sheets.put(name, sd);
        return sd;
    }

    // ------------------------------------------------------------------ adressage

    static int colIndex(String letters) {
        int n = 0;
        for (int i = 0; i < letters.length(); i++) n = n * 26 + (letters.charAt(i) - 'A' + 1);
        return n;
    }

    private static int refRow(String ref) {
        int i = 0;
        while (i < ref.length() && Character.isLetter(ref.charAt(i))) i++;
        return Integer.parseInt(ref.substring(i));
    }

    private static int refCol(String ref) {
        int i = 0;
        while (i < ref.length() && Character.isLetter(ref.charAt(i))) i++;
        return colIndex(ref.substring(0, i));
    }

    private Element findCell(SheetDoc sd, String ref, boolean create) {
        int row = refRow(ref), col = refCol(ref);
        Element rowEl = sd.rows.get(row);
        if (rowEl == null) {
            if (!create) return null;
            rowEl = sd.doc.createElementNS(NS, "row");
            rowEl.setAttribute("r", String.valueOf(row));
            Node before = null;
            for (Node c = sd.sheetData.getFirstChild(); c != null; c = c.getNextSibling()) {
                if (c instanceof Element && Integer.parseInt(((Element) c).getAttribute("r")) > row) { before = c; break; }
            }
            sd.sheetData.insertBefore(rowEl, before);
            sd.rows.put(row, rowEl);
        }
        Node before = null;
        for (Node c = rowEl.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (!(c instanceof Element)) continue;
            Element ce = (Element) c;
            if (ref.equals(ce.getAttribute("r"))) return ce;
            if (before == null && refCol(ce.getAttribute("r")) > col) before = c;
        }
        if (!create) return null;
        Element cell = sd.doc.createElementNS(NS, "c");
        cell.setAttribute("r", ref);
        rowEl.insertBefore(cell, before);
        return cell;
    }

    private static Element child(Element parent, String localName) {
        for (Node c = parent.getFirstChild(); c != null; c = c.getNextSibling()) {
            if (c instanceof Element && localName.equals(c.getLocalName())) return (Element) c;
        }
        return null;
    }

    private static void clearContent(Element cell) {
        while (cell.getFirstChild() != null) cell.removeChild(cell.getFirstChild());
        cell.removeAttribute("t");
    }

    // ------------------------------------------------------------------ valeurs

    public Cell get(String sheetName, String ref) throws Exception {
        Cell out = new Cell();
        Element c = findCell(sheet(sheetName), ref, false);
        if (c == null) return out;
        String t = c.getAttribute("t");
        Element v = child(c, "v");
        String vt = v == null ? "" : v.getTextContent();
        if ("s".equals(t)) {
            if (!vt.isEmpty()) out.text = shared.get(Integer.parseInt(vt.trim()));
        } else if ("inlineStr".equals(t)) {
            Element is = child(c, "is");
            if (is != null) out.text = collectText(is);
        } else if ("str".equals(t) || "e".equals(t) || "b".equals(t)) {
            out.text = vt;
        } else if (!vt.isEmpty()) {
            out.numeric = true;
            out.num = Double.parseDouble(vt.trim());
            out.text = vt;
        }
        return out;
    }

    public void setText(String sheetName, String ref, String text) throws Exception {
        SheetDoc sd = sheet(sheetName);
        Element c = findCell(sd, ref, true);
        clearContent(c);
        if (text != null && !text.isEmpty()) {
            c.setAttribute("t", "inlineStr");
            Element is = sd.doc.createElementNS(NS, "is");
            Element t = sd.doc.createElementNS(NS, "t");
            t.setAttributeNS("http://www.w3.org/XML/1998/namespace", "xml:space", "preserve");
            t.setTextContent(text);
            is.appendChild(t);
            c.appendChild(is);
        }
        dirty.add(sheetName);
    }

    public void setNumber(String sheetName, String ref, double value) throws Exception {
        SheetDoc sd = sheet(sheetName);
        Element c = findCell(sd, ref, true);
        clearContent(c);
        Element v = sd.doc.createElementNS(NS, "v");
        v.setTextContent(value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value));
        c.appendChild(v);
        dirty.add(sheetName);
    }

    // ------------------------------------------------------------------ écriture

    private static byte[] serialize(Document doc) throws Exception {
        doc.setXmlStandalone(true);
        Transformer tf = TransformerFactory.newInstance().newTransformer();
        tf.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        tf.transform(new DOMSource(doc), new StreamResult(bos));
        return bos.toByteArray();
    }

    /**
     * Produit le .xlsx modifié. Force le recalcul à l'ouverture (Excel et LibreOffice) pour que
     * Statut, Reste à percevoir, Synthèse, Commande... soient à jour sur le PC.
     */
    public byte[] save() throws Exception {
        for (String name : dirty) parts.put(sheetPaths.get(name), serialize(sheets.get(name).doc));

        Document wb = parse(parts.get("xl/workbook.xml"));
        NodeList cp = wb.getElementsByTagNameNS(NS, "calcPr");
        Element calc;
        if (cp.getLength() > 0) {
            calc = (Element) cp.item(0);
        } else {
            calc = wb.createElementNS(NS, "calcPr");
            wb.getDocumentElement().appendChild(calc);
        }
        calc.setAttribute("fullCalcOnLoad", "1");
        parts.put("xl/workbook.xml", serialize(wb));

        // Retire les résultats en cache des formules : LibreOffice (réglage « ne jamais recalculer »
        // à l'ouverture) et Excel les recalculent alors au chargement.
        java.util.regex.Pattern cached = java.util.regex.Pattern.compile(
            "(<f(?:\\s[^>]*)?(?:/>|>[^<]*</f>))\\s*(?:<v>[^<]*</v>|<v/>)");
        for (Map.Entry<String, byte[]> en : parts.entrySet()) {
            String name = en.getKey();
            if (name.startsWith("xl/worksheets/") && name.endsWith(".xml")) {
                String xml = new String(en.getValue(), StandardCharsets.UTF_8);
                en.setValue(cached.matcher(xml).replaceAll("$1").getBytes(StandardCharsets.UTF_8));
            }
        }

        byte[] app = parts.get("docProps/app.xml");
        if (app != null) {
            String s = new String(app, StandardCharsets.UTF_8);
            s = s.replaceAll("<Application>[^<]*</Application>", "<Application>SuiviDotationAndroid</Application>");
            parts.put("docProps/app.xml", s.getBytes(StandardCharsets.UTF_8));
        }

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ZipOutputStream zout = new ZipOutputStream(bos);
        for (Map.Entry<String, byte[]> en : parts.entrySet()) {
            zout.putNextEntry(new ZipEntry(en.getKey()));
            zout.write(en.getValue());
            zout.closeEntry();
        }
        zout.close();
        return bos.toByteArray();
    }
}
