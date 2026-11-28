package fr.dotation.suivi;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.util.ArrayList;
import java.util.List;

/** Accès à un dossier choisi par l'utilisateur (clé USB, carte SD, dossier quelconque) via le sélecteur Android. */
public class TreeFiles {
    public static class Entry {
        public String name;
        public String mime;
        public Uri uri;

        public boolean isDir() {
            return DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
        }
    }

    /** Document racine du dossier choisi. */
    public static Uri root(Uri tree) {
        return DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
    }

    public static List<Entry> list(ContentResolver cr, Uri tree, Uri parentDoc) throws Exception {
        List<Entry> out = new ArrayList<Entry>();
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(parentDoc));
        Cursor c = cr.query(children, new String[]{
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null);
        if (c == null) throw new Exception("Dossier illisible (clé retirée ?).");
        try {
            while (c.moveToNext()) {
                Entry e = new Entry();
                e.name = c.getString(1);
                e.mime = c.getString(2);
                e.uri = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0));
                out.add(e);
            }
        } finally {
            c.close();
        }
        return out;
    }

    /** Sous-dossier (créé s'il n'existe pas) directement sous la racine du dossier choisi. */
    public static Uri ensureDir(ContentResolver cr, Uri tree, String name) throws Exception {
        Uri root = root(tree);
        for (Entry e : list(cr, tree, root)) {
            if (e.isDir() && name.equals(e.name)) return e.uri;
        }
        Uri created = DocumentsContract.createDocument(cr, root, DocumentsContract.Document.MIME_TYPE_DIR, name);
        if (created == null) throw new Exception("Création du dossier « " + name + " » impossible.");
        return created;
    }

    public static Uri createFile(ContentResolver cr, Uri dir, String mime, String name) throws Exception {
        Uri f = DocumentsContract.createDocument(cr, dir, mime, name);
        if (f == null) throw new Exception("Création du fichier « " + name + " » impossible.");
        return f;
    }

    /** Nom affichable du dossier choisi (ex. « CLE_USB » ou « Dotation »). */
    public static String displayName(ContentResolver cr, Uri tree) {
        Cursor c = null;
        try {
            c = cr.query(root(tree), new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return "dossier choisi";
    }
}
