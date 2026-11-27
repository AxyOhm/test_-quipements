package fr.dotation.suivi;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Règles métier : lecture des élèves dans les onglets « Section k » et enregistrement des remises. */
public class Dotation {
    public static final int NSEC = 6;
    public static final int FIRST_ROW = 5;
    public static final int LAST_ROW = 44;
    public static final String EQUIPE = "Déjà équipé";

    public static final String[] ARTICLES = {
        "Gilet pare-balles", "Ceinturon", "Étui tenue", "Étui civile",
        "Menottes + étui porte-menottes", "Étui porte-chargeur"
    };
    /** Colonnes « date de perception » des 6 articles dans les onglets Section. */
    public static final String[] DATE_COLS = {"I", "K", "L", "M", "N", "O"};
    static final String COL_NOM = "B", COL_PRENOM = "C", COL_SEXE = "D", COL_TAILLE = "E", COL_GILET = "F",
        COL_LAT = "G", COL_FLAG = "H", COL_SERIE = "J", COL_SIGN = "P";

    public static class Student {
        public int section;
        public int row;
        public String nom = "", prenom = "", sexe = "", taille = "", gilet = "", lat = "", flag = "", serie = "";
        /** "" = pas encore perçu ; sinon date jj/mm/aaaa ou « Déjà équipé ». */
        public String[] art = new String[6];

        public String label() {
            return (nom + " " + prenom).trim();
        }

        public int covered() {
            int n = 0;
            for (String a : art) if (!a.isEmpty()) n++;
            return n;
        }

        public String missing() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                if (art[i].isEmpty()) {
                    if (sb.length() > 0) sb.append(", ");
                    sb.append(ARTICLES[i]);
                }
            }
            return sb.toString();
        }

        public String reference(int i) {
            switch (i) {
                case 0: return gilet.isEmpty() ? "(gilet non renseigné)" : gilet;
                case 1: return taille.isEmpty() ? "(ceinturon non renseigné)" : taille;
                case 2: return "Étui tenue - " + (lat.isEmpty() ? "(latéralité ?)" : lat);
                case 3: return "Étui civile - " + (lat.isEmpty() ? "(latéralité ?)" : lat);
                case 4: return "Lot menottes + étui porte-menottes";
                default: return "Étui porte-chargeur";
            }
        }
    }

    public final XlsxBook book;
    public final List<List<Student>> sections = new ArrayList<List<Student>>();
    /** Listes de choix lues dans l'onglet « Paramètres ». */
    public final List<String> belts = new ArrayList<String>();
    public final List<String> gilM = new ArrayList<String>();
    public final List<String> gilF = new ArrayList<String>();
    public final List<String> lats = new ArrayList<String>();
    public final List<String> sexes = new ArrayList<String>();

    public Dotation(XlsxBook book) throws Exception {
        this.book = book;
        checkStructure();
        reload();
    }

    private void checkStructure() throws Exception {
        for (int k = 1; k <= NSEC; k++) {
            if (!book.hasSheet("Paramètres")) throw new Exception("Onglet « Paramètres » introuvable : ce n'est pas le tableau de suivi de dotation.");
            if (!book.hasSheet("Section " + k)) throw new Exception("Onglet « Section " + k + " » introuvable : ce n'est pas le tableau de suivi de dotation.");
        }
        String[][] expect = {{"B4", "Nom"}, {"D4", "Sexe"}, {"I4", "Gilet pare-balles"}, {"J4", "N° de série du gilet"},
            {"K4", "Ceinturon"}, {"O4", "Étui porte-chargeur"}, {"P4", "Signature de l'élève"}};
        for (String[] e : expect) {
            String got = book.get("Section 1", e[0]).text;
            if (!got.equals(e[1])) {
                throw new Exception("Version du tableau incompatible : la cellule " + e[0] + " de « Section 1 » devrait contenir « " + e[1] + " » (trouvé : « " + got + " »).");
            }
        }
    }

    private void readList(List<String> out, String col, int from, int to) throws Exception {
        out.clear();
        for (int r = from; r <= to; r++) {
            String v = book.get("Paramètres", col + r).text.trim();
            if (!v.isEmpty()) out.add(v);
        }
    }

    public void reload() throws Exception {
        readList(belts, "A", 5, 16);
        readList(lats, "B", 5, 6);
        readList(sexes, "C", 5, 6);
        readList(gilM, "E", 5, 104);
        readList(gilF, "F", 5, 104);
        sections.clear();
        for (int k = 1; k <= NSEC; k++) {
            String sh = "Section " + k;
            List<Student> list = new ArrayList<Student>();
            for (int r = FIRST_ROW; r <= LAST_ROW; r++) {
                String nom = book.get(sh, COL_NOM + r).text.trim();
                if (nom.isEmpty()) continue;
                Student s = new Student();
                s.section = k;
                s.row = r;
                s.nom = nom;
                s.prenom = book.get(sh, COL_PRENOM + r).text.trim();
                s.sexe = book.get(sh, COL_SEXE + r).text.trim();
                s.taille = book.get(sh, COL_TAILLE + r).text.trim();
                s.gilet = book.get(sh, COL_GILET + r).text.trim();
                s.lat = book.get(sh, COL_LAT + r).text.trim();
                s.flag = book.get(sh, COL_FLAG + r).text.trim();
                s.serie = book.get(sh, COL_SERIE + r).text.trim();
                for (int i = 0; i < 6; i++) {
                    XlsxBook.Cell c = book.get(sh, DATE_COLS[i] + r);
                    if (c.numeric) s.art[i] = formatDate(fromSerial(c.num));
                    else s.art[i] = c.text.trim();
                }
                list.add(s);
            }
            sections.add(list);
        }
    }

    // ------------------------------------------------------------------ dates

    private static final long BASE = LocalDate.of(1899, 12, 30).toEpochDay();

    public static double toSerial(LocalDate d) {
        return (double) (d.toEpochDay() - BASE);
    }

    public static LocalDate fromSerial(double v) {
        return LocalDate.ofEpochDay(BASE + (long) Math.floor(v));
    }

    public static String formatDate(LocalDate d) {
        return String.format(java.util.Locale.ROOT, "%02d/%02d/%04d", d.getDayOfMonth(), d.getMonthValue(), d.getYear());
    }

    private static final java.util.regex.Pattern DATE_RE = java.util.regex.Pattern.compile("(\\d{2})/(\\d{2})/(\\d{4})");

    static LocalDate lastSignatureDate(String text) {
        LocalDate res = null;
        java.util.regex.Matcher m = DATE_RE.matcher(text == null ? "" : text);
        while (m.find()) {
            try {
                LocalDate d = LocalDate.of(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
                if (res == null || d.isAfter(res)) res = d;
            } catch (Exception ignored) {
            }
        }
        return res;
    }

    // ------------------------------------------------------------------ règles

    /** Vrai si ce n° de série est déjà utilisé par un autre élève (toutes sections). */
    public boolean serialUsedByOther(String serial, Student me) {
        for (List<Student> list : sections) {
            for (Student s : list) {
                if (s == me) continue;
                if (!s.serie.isEmpty() && s.serie.equalsIgnoreCase(serial)) return true;
            }
        }
        return false;
    }

    /** Enregistre les mesures d'un élève (sexe, ceinturon, gilet, latéralité, articles « Déjà équipé »). */
    public void saveMeasures(Student s, String sexe, String taille, String gilet, String lat, boolean[] equipe, boolean flagOn) throws Exception {
        String sh = "Section " + s.section;
        int r = s.row;
        if (!sexe.equals(s.sexe)) { book.setText(sh, COL_SEXE + r, sexe); s.sexe = sexe; }
        if (!taille.equals(s.taille)) { book.setText(sh, COL_TAILLE + r, taille); s.taille = taille; }
        if (!gilet.equals(s.gilet)) { book.setText(sh, COL_GILET + r, gilet); s.gilet = gilet; }
        if (!lat.equals(s.lat)) { book.setText(sh, COL_LAT + r, lat); s.lat = lat; }
        boolean any = false;
        for (int i = 0; i < 6; i++) {
            if (equipe[i] && s.art[i].isEmpty()) {
                book.setText(sh, DATE_COLS[i] + r, EQUIPE);
                s.art[i] = EQUIPE;
            } else if (!equipe[i] && EQUIPE.equals(s.art[i])) {
                book.setText(sh, DATE_COLS[i] + r, "");
                s.art[i] = "";
            }
            if (EQUIPE.equals(s.art[i])) any = true;
        }
        String flag = (flagOn || any) ? "Oui" : "";
        if (!flag.equals(s.flag)) { book.setText(sh, COL_FLAG + r, flag); s.flag = flag; }
    }

    /**
     * Enregistre dans le classeur (en mémoire) une remise : dates des articles cochés, n° de série du gilet,
     * trace de signature dans la colonne « Signature de l'élève ». Appeler ensuite book.save().
     */
    public void deliver(Student s, boolean[] checked, LocalDate date, String serial, boolean signed) throws Exception {
        String sh = "Section " + s.section;
        for (int i = 0; i < 6; i++) {
            if (checked[i]) {
                book.setNumber(sh, DATE_COLS[i] + s.row, toSerial(date));
                s.art[i] = formatDate(date);
            }
        }
        if (serial != null && !serial.equals(s.serie)) {
            book.setText(sh, COL_SERIE + s.row, serial);
            s.serie = serial;
        }
        if (signed) {
            // La colonne « Signature de l'élève » ne garde que la DERNIÈRE date de signature (elle écrase la précédente).
            // L'historique complet est dans les décharges PDF.
            LocalDate last = lastSignatureDate(book.get(sh, COL_SIGN + s.row).text);
            if (last == null || !date.isBefore(last)) {
                book.setText(sh, COL_SIGN + s.row, "Signé sur tablette le " + formatDate(date));
            }
        }
    }
}
