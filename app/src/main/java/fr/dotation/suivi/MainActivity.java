package fr.dotation.suivi;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.ProgressDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int REQ_PICK = 1, REQ_TREE = 2;
    private static final int S_HOME = 0, S_LIST = 1, S_DIST = 2, S_MEAS = 3;
    private static final String XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private interface Setter {
        void set(String v);
    }

    private SharedPreferences prefs;
    private Uri fileUri;
    private Uri workTree;          // dossier de travail choisi (clé USB…) ; null = Téléchargements
    private XlsxBook book;
    private Dotation dot;
    private String status = "";

    private int screen = S_HOME;
    private int mode = 0;                       // 0 = distribution, 1 = mesures
    private int curSection = 1;
    private List<Dotation.Student> navList = new ArrayList<Dotation.Student>();
    private int navIndex = 0;
    private Dotation.Student curStudent;

    // fiche distribution
    private boolean[] checked = new boolean[6];
    private LocalDate pickedDate = LocalDate.now();
    private EditText serialEt;
    private SignatureView sigView;
    private Button dateBtn;

    // fiche mesures
    private String mSexe = "", mTaille = "", mGilet = "", mLat = "";
    private boolean[] mEquipe = new boolean[6];
    private boolean mFlag = false;
    private Button bSexe, bTaille, bGilet, bLat;

    // balayage (swipe)
    private float downX, downY;
    private long downT;
    private boolean tracking = false, downOnSig = false;

    // ------------------------------------------------------------------ cycle de vie

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("dotation", Context.MODE_PRIVATE);
        String s = prefs.getString("uri", null);
        if (s != null) fileUri = Uri.parse(s);
        mode = prefs.getInt("mode", 1);   // par défaut : Mesures (ordre chronologique)
        String wt = prefs.getString("workTree", null);
        if (wt != null) workTree = Uri.parse(wt);
        showHome();
        if (fileUri != null) loadFile();
    }

    @Override
    public void onBackPressed() {
        if (screen == S_DIST || screen == S_MEAS) guard(new Runnable() {
            @Override
            public void run() {
                showList(curSection);
            }
        });
        else if (screen == S_LIST) showHome();
        else super.onBackPressed();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_TREE && res == RESULT_OK && data != null && data.getData() != null) {
            Uri tree = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception e) {
                alert("Attention", "Droit d'accès permanent non accordé : le dossier devra être re-sélectionné à chaque lancement.");
            }
            workTree = tree;
            prefs.edit().putString("workTree", tree.toString()).apply();
            if (screen == S_HOME) showHome();
            return;
        }
        if (req == REQ_PICK && res == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception e) {
                alert("Attention", "Droit d'accès permanent non accordé : il faudra re-sélectionner le fichier à chaque lancement.");
            }
            fileUri = uri;
            prefs.edit().putString("uri", uri.toString()).apply();
            loadFile();
        }
    }

    private void pickWorkFolder() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        startActivityForResult(i, REQ_TREE);
    }

    /** Liste les tableurs .xlsx du dossier de travail (racine et sous-dossiers directs) et en ouvre un. */
    private void openFromWorkFolder() {
        final Uri tree = workTree;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    ContentResolver cr = getContentResolver();
                    final List<String> names = new ArrayList<String>();
                    final List<Uri> uris = new ArrayList<Uri>();
                    Uri root = TreeFiles.root(tree);
                    for (TreeFiles.Entry e : TreeFiles.list(cr, tree, root)) {
                        if (e.isDir()) {
                            if (e.name.equalsIgnoreCase("sauvegardes")) continue;
                            try {
                                for (TreeFiles.Entry f : TreeFiles.list(cr, tree, e.uri)) {
                                    if (!f.isDir() && f.name.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
                                        names.add(e.name + "/" + f.name);
                                        uris.add(f.uri);
                                    }
                                }
                            } catch (Exception ignored) {
                            }
                        } else if (e.name.toLowerCase(Locale.ROOT).endsWith(".xlsx")) {
                            names.add(e.name);
                            uris.add(e.uri);
                        }
                    }
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (names.isEmpty()) {
                                alert("Aucun tableur trouvé", "Aucun fichier .xlsx dans le dossier de travail. Copier le tableur dans ce dossier (depuis le PC), puis réessayer.");
                                return;
                            }
                            new AlertDialog.Builder(MainActivity.this).setTitle("Tableur à ouvrir")
                                .setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int which) {
                                        fileUri = uris.get(which);
                                        prefs.edit().putString("uri", fileUri.toString()).apply();
                                        loadFile();
                                    }
                                }).show();
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            alert("Dossier de travail inaccessible", String.valueOf(e.getMessage()) + "\n\nClé USB branchée ?");
                        }
                    });
                }
            }
        }).start();
    }

    /** Détecte un balayage horizontal sur les fiches élève : gauche = élève suivant, droite = précédent. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (screen == S_DIST || screen == S_MEAS) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getRawX();
                    downY = ev.getRawY();
                    downT = ev.getEventTime();
                    tracking = true;
                    downOnSig = false;
                    if (screen == S_DIST && sigView != null) {
                        Rect r = new Rect();
                        if (sigView.getGlobalVisibleRect(r) && r.contains((int) downX, (int) downY)) downOnSig = true;
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    if (tracking && !downOnSig) {
                        float dx = ev.getRawX() - downX, dy = ev.getRawY() - downY;
                        if (Math.abs(dx) > dp(110) && Math.abs(dx) > 2 * Math.abs(dy) && ev.getEventTime() - downT < 900) {
                            final int target = dx < 0 ? navIndex + 1 : navIndex - 1;
                            new Handler(Looper.getMainLooper()).post(new Runnable() {
                                @Override
                                public void run() {
                                    navTo(target);
                                }
                            });
                        }
                    }
                    tracking = false;
                    break;
                case MotionEvent.ACTION_CANCEL:
                    tracking = false;
                    break;
                default:
                    break;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    // ------------------------------------------------------------------ utilitaires UI

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private LinearLayout vbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(14), dp(14), dp(14), dp(14));
        return l;
    }

    private TextView text(String t, int sp, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(sp);
        tv.setTextColor(Color.BLACK);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private Button button(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setOnClickListener(l);
        return b;
    }

    private void margin(View v, int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(top);
        v.setLayoutParams(lp);
    }

    private void alert(String title, String msg) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("OK", null).show();
    }

    private void toast(String m) {
        Toast.makeText(this, m, Toast.LENGTH_LONG).show();
    }

    private String displayName(Uri uri) {
        try {
            Cursor c = getContentResolver().query(uri, null, null, null, null);
            if (c != null) {
                try {
                    if (c.moveToFirst()) {
                        int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                        if (i >= 0) return c.getString(i);
                    }
                } finally {
                    c.close();
                }
            }
        } catch (Exception ignored) {
        }
        return uri.getLastPathSegment();
    }

    /** Liste de choix ; la première entrée permet d'effacer la valeur. */
    private void choose(String title, final List<String> options, final Setter setter) {
        final String[] items = new String[options.size() + 1];
        items[0] = "— effacer —";
        for (int i = 0; i < options.size(); i++) items[i + 1] = options.get(i);
        new AlertDialog.Builder(this).setTitle(title).setItems(items, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int which) {
                setter.set(which == 0 ? "" : options.get(which - 1));
            }
        }).show();
    }

    // ------------------------------------------------------------------ fichier : chargement / écriture

    private void pickFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{XLSX_MIME, "application/octet-stream"});
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            // Le sélecteur s'ouvre directement dans le dossier Téléchargements (Download).
            i.putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                DocumentsContract.buildDocumentUri("com.android.providers.downloads.documents", "downloads"));
        } catch (Exception ignored) {
        }
        startActivityForResult(i, REQ_PICK);
    }

    private void loadFile() {
        status = "Chargement du tableur…";
        dot = null;
        book = null;
        if (screen == S_HOME) showHome();
        final Uri uri = fileUri;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    InputStream in = getContentResolver().openInputStream(uri);
                    final XlsxBook b;
                    try {
                        b = XlsxBook.read(in);
                    } finally {
                        in.close();
                    }
                    final Dotation d = new Dotation(b);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            book = b;
                            dot = d;
                            status = "";
                            showHome();
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            status = "Échec du chargement.";
                            screen = S_HOME;
                            showHome();
                            alert("Impossible d'ouvrir le tableur", String.valueOf(e.getMessage()));
                        }
                    });
                }
            }
        }).start();
    }

    private File baseDir() {
        File d = getExternalFilesDir(null);
        return d != null ? d : getFilesDir();
    }

    /**
     * Sauvegarde du tableur AVANT la première modification de la journée :
     * Download/Dotation/sauvegardes/avant_AAAA-MM-JJ_HHMMSS.xlsx. Retourne un avertissement éventuel.
     */
    private String backupOncePerDay() {
        String key = LocalDate.now() + "|" + fileUri;
        if (key.equals(prefs.getString("lastBackup", ""))) return "";
        try {
            String stamp = new SimpleDateFormat("yyyy-MM-dd_HHmmss", Locale.FRANCE).format(new Date());
            saveOutput(book.originalBytes(), "sauvegardes", "avant_" + stamp + ".xlsx", XLSX_MIME);
            prefs.edit().putString("lastBackup", key).apply();
            return "";
        } catch (Exception e) {
            return "\nATTENTION : la sauvegarde du tableur n'a pas pu être faite (" + e.getMessage() + ").";
        }
    }

    private void writeToUri(byte[] data) throws Exception {
        OutputStream os = getContentResolver().openOutputStream(fileUri, "wt");
        if (os == null) throw new Exception("Écriture impossible dans ce fichier.");
        try {
            os.write(data);
            os.flush();
        } finally {
            os.close();
        }
    }

    private void verifyWritten() throws Exception {
        InputStream in = getContentResolver().openInputStream(fileUri);
        try {
            new Dotation(XlsxBook.read(in));
        } finally {
            in.close();
        }
    }

    private static String ascii(String t) {
        String n = Normalizer.normalize(t, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.replaceAll("[^A-Za-z0-9_.-]", "_");
    }

    /** Dossier du jour : jj-mm-aaaa (le caractère « / » est interdit dans un nom de dossier). */
    private static String folderName(LocalDate d) {
        return Dotation.formatDate(d).replace('/', '-');
    }

    /**
     * Écrit un fichier dans Download/Dotation/<sousDossier>/ (dossier Téléchargements du téléphone).
     * Retourne le chemin lisible. Avant Android 10 : dossier de l'application.
     */
    private String saveToDownloads(byte[] data, String sub, String fileName, String mime) throws Exception {
        if (Build.VERSION.SDK_INT >= 29) {
            String rel = "Download/Dotation/" + sub;
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, rel);
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri col = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
            Uri uri = getContentResolver().insert(col, v);
            if (uri == null) throw new Exception("Création du fichier impossible.");
            OutputStream os = getContentResolver().openOutputStream(uri);
            if (os == null) throw new Exception("Écriture du fichier impossible.");
            try {
                os.write(data);
                os.flush();
            } finally {
                os.close();
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            getContentResolver().update(uri, done, null, null);
            return rel + "/" + fileName;
        } else {
            File dir = new File(baseDir(), sub);
            dir.mkdirs();
            FileOutputStream fo = new FileOutputStream(new File(dir, fileName));
            try {
                fo.write(data);
            } finally {
                fo.close();
            }
            return dir.getAbsolutePath() + "/" + fileName;
        }
    }

    /**
     * Range une sortie (sauvegarde, PDF) dans le dossier de travail choisi (clé USB…) s'il y en a un,
     * sinon dans Download/Dotation. Si le dossier de travail est indisponible (clé retirée), repli sur Téléchargements.
     */
    private String saveOutput(byte[] data, String sub, String fileName, String mime) throws Exception {
        if (workTree != null) {
            try {
                ContentResolver cr = getContentResolver();
                Uri dir = TreeFiles.ensureDir(cr, workTree, sub);
                Uri f = TreeFiles.createFile(cr, dir, mime, fileName);
                OutputStream os = cr.openOutputStream(f);
                if (os == null) throw new Exception("Écriture impossible.");
                try {
                    os.write(data);
                    os.flush();
                } finally {
                    os.close();
                }
                return TreeFiles.displayName(cr, workTree) + "/" + sub + "/" + fileName;
            } catch (Exception e) {
                return saveToDownloads(data, sub, fileName, mime)
                    + "  [dossier de travail indisponible : " + e.getMessage() + " — enregistré dans Téléchargements]";
            }
        }
        return saveToDownloads(data, sub, fileName, mime);
    }

    // ------------------------------------------------------------------ navigation entre élèves

    private boolean hasPending() {
        if (curStudent == null) return false;
        if (screen == S_DIST) {
            for (boolean c : checked) if (c) return true;
            if (sigView != null && !sigView.isEmpty()) return true;
            if (serialEt != null && !serialEt.getText().toString().trim().equals(curStudent.serie)) return true;
            return false;
        }
        if (screen == S_MEAS) {
            Dotation.Student s = curStudent;
            if (!mSexe.equals(s.sexe) || !mTaille.equals(s.taille) || !mGilet.equals(s.gilet) || !mLat.equals(s.lat)) return true;
            for (int i = 0; i < 6; i++) if (mEquipe[i] != Dotation.EQUIPE.equals(s.art[i])) return true;
            return false;
        }
        return false;
    }

    /** Exécute l'action, après confirmation si des saisies ne sont pas enregistrées. */
    private void guard(final Runnable action) {
        if (!hasPending()) {
            action.run();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Saisies non enregistrées")
            .setMessage("Les saisies de cette fiche seront perdues. Continuer ?")
            .setPositiveButton("Continuer", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int w) {
                    action.run();
                }
            }).setNegativeButton("Rester", null).show();
    }

    private void navTo(final int target) {
        if (target < 0) {
            toast("Premier élève de la liste.");
            return;
        }
        if (target >= navList.size()) {
            toast("Dernier élève de la liste.");
            return;
        }
        guard(new Runnable() {
            @Override
            public void run() {
                navIndex = target;
                showStudent();
            }
        });
    }

    private void openStudent(List<Dotation.Student> list, int idx) {
        navList = new ArrayList<Dotation.Student>(list);
        navIndex = idx;
        showStudent();
    }

    private void showStudent() {
        curStudent = navList.get(navIndex);
        if (mode == 0) showDetail(curStudent);
        else showMeasures(curStudent);
    }

    /** Barre commune aux fiches : retour, élève précédent / suivant, choix Distribution / Mesures. */
    private LinearLayout studentBar() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        Button back = button("← Liste", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                guard(new Runnable() {
                    @Override
                    public void run() {
                        showList(curSection);
                    }
                });
            }
        });
        Button prev = button("‹", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                navTo(navIndex - 1);
            }
        });
        Button next = button("›", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                navTo(navIndex + 1);
            }
        });
        TextView pos = text((navIndex + 1) + " / " + navList.size(), 15, true);
        pos.setGravity(android.view.Gravity.CENTER);
        row.addView(back, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
        row.addView(prev, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(pos, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(next, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(row);

        col.addView(modeToggle(new Runnable() {
            @Override
            public void run() {
                showStudent();
            }
        }, true));
        TextView tip = text("Glisser vers la gauche / la droite : élève suivant / précédent", 11, false);
        tip.setTextColor(0xFF777777);
        col.addView(tip);
        return col;
    }

    /** Deux boutons « Distribution » / « Mesures » ; le mode actif est mis en évidence. */
    private LinearLayout modeToggle(final Runnable afterChange, final boolean useGuard) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        // Ordre chronologique : Mesures (à gauche) puis Distribution (à droite)
        String[] names = {"Mesures", "Distribution"};
        for (int m = 0; m < 2; m++) {
            final int mm = (m == 0) ? 1 : 0;      // 1 = mesures, 0 = distribution
            Button b = button(names[m], new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (mode == mm) return;
                    Runnable go = new Runnable() {
                        @Override
                        public void run() {
                            mode = mm;
                            prefs.edit().putInt("mode", mm).apply();   // le dernier mode utilisé est mémorisé
                            afterChange.run();
                        }
                    };
                    if (useGuard) guard(go);
                    else go.run();
                }
            });
            if (mode == mm) {
                b.setTypeface(Typeface.DEFAULT_BOLD);
                b.setBackgroundColor(0xFF000000);
                b.setTextColor(Color.WHITE);
            }
            row.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return row;
    }

    // ------------------------------------------------------------------ écran : accueil

    private void showHome() {
        screen = S_HOME;
        curStudent = null;
        LinearLayout root = vbox();
        root.addView(text("Suivi de dotation", 24, true));
        root.addView(text("Élèves policiers", 15, false));

        String fn = fileUri == null ? "Aucun tableur choisi" : "Tableur : " + displayName(fileUri);
        TextView f = text(fn, 14, false);
        margin(f, 14);
        root.addView(f);
        if (!status.isEmpty()) {
            TextView st = text(status, 14, true);
            margin(st, 6);
            root.addView(st);
        }
        Button pick = button(fileUri == null ? "Choisir le tableur (.xlsx)" : "Changer de tableur", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickFile();
            }
        });
        margin(pick, 10);
        root.addView(pick);

        TextView wt = text("Emplacement des PDF et sauvegardes", 16, true);
        margin(wt, 18);
        root.addView(wt);
        String where = workTree == null ? "Téléchargements : Download/Dotation/"
            : "Dossier choisi : " + TreeFiles.displayName(getContentResolver(), workTree) + "  (PDF dans jj-mm-aaaa/, copies dans sauvegardes/)";
        root.addView(text(where, 13, false));
        Button chooseW = button(workTree == null ? "Choisir un dossier de travail (clé USB, carte SD…)" : "Changer de dossier de travail",
            new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pickWorkFolder();
                }
            });
        margin(chooseW, 6);
        root.addView(chooseW);
        if (workTree != null) {
            Button openW = button("Ouvrir un tableur du dossier de travail", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openFromWorkFolder();
                }
            });
            margin(openW, 4);
            root.addView(openW);
            Button backD = button("Revenir à Téléchargements", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    workTree = null;
                    prefs.edit().remove("workTree").apply();
                    showHome();
                }
            });
            margin(backD, 4);
            root.addView(backD);
        }

        if (dot != null) {
            Button reload = button("Recharger le tableur", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    loadFile();
                }
            });
            margin(reload, 4);
            root.addView(reload);
            TextView t = text("Sections", 18, true);
            margin(t, 18);
            root.addView(t);
            for (int k = 1; k <= Dotation.NSEC; k++) {
                final int sec = k;
                List<Dotation.Student> list = dot.sections.get(k - 1);
                int complete = 0;
                for (Dotation.Student s : list) if (s.covered() == 6) complete++;
                Button b = button("Section " + k + "  —  " + list.size() + " élèves  —  " + complete + " complets",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            showList(sec);
                        }
                    });
                margin(b, 6);
                root.addView(b);
            }
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    // ------------------------------------------------------------------ écran : liste d'une section

    private void showList(int sec) {
        screen = S_LIST;
        curSection = sec;
        curStudent = null;
        final List<Dotation.Student> all = dot.sections.get(sec - 1);
        final List<Dotation.Student> shown = new ArrayList<Dotation.Student>(all);

        final LinearLayout root = vbox();
        root.addView(button("← Sections", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showHome();
            }
        }));
        TextView title = text("Section " + sec, 22, true);
        margin(title, 6);
        root.addView(title);
        root.addView(text("Toucher un élève pour ouvrir sa fiche :", 13, false));
        root.addView(modeToggle(new Runnable() {
            @Override
            public void run() {
                showList(curSection);
            }
        }, false));
        final EditText search = new EditText(this);
        search.setHint("Rechercher un élève");
        search.setSingleLine(true);
        root.addView(search);

        final ListView lv = new ListView(this);
        final BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return shown.size();
            }

            @Override
            public Object getItem(int i) {
                return shown.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public View getView(int i, View convert, ViewGroup parent) {
                Dotation.Student s = shown.get(i);
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(12), dp(10), dp(12), dp(10));
                int cov = s.covered();
                row.setBackgroundColor(cov == 6 ? 0xFFDFF5E1 : (cov == 0 ? Color.WHITE : 0xFFFFF0E0));
                row.addView(text(s.label(), 17, true));
                String meas = (s.taille.isEmpty() || s.gilet.isEmpty() || s.lat.isEmpty() || s.sexe.isEmpty()) ? "mesures à prendre — " : "";
                String st = cov == 6 ? "Dotation complète" : meas + cov + "/6 — manque : " + s.missing();
                row.addView(text(st, 13, false));
                return row;
            }
        };
        lv.setAdapter(adapter);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                openStudent(shown, pos);
            }
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                String q = e.toString().trim().toLowerCase(Locale.FRANCE);
                shown.clear();
                for (Dotation.Student s : all) if (q.isEmpty() || s.label().toLowerCase(Locale.FRANCE).contains(q)) shown.add(s);
                adapter.notifyDataSetChanged();
            }
        });
        root.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    // ------------------------------------------------------------------ écran : distribution

    private void showDetail(final Dotation.Student s) {
        screen = S_DIST;
        checked = new boolean[6];
        pickedDate = LocalDate.now();

        LinearLayout root = vbox();
        root.addView(studentBar());
        TextView name = text(s.label(), 24, true);
        margin(name, 6);
        root.addView(name);
        String sub = "Section " + s.section + (s.sexe.isEmpty() ? "" : "  —  " + s.sexe)
            + (s.flag.equalsIgnoreCase("Oui") ? "  —  arrivé déjà équipé en partie" : "");
        root.addView(text(sub, 14, false));

        for (int i = 0; i < 6; i++) {
            final int idx = i;
            if (!s.art[i].isEmpty()) {
                boolean eq = s.art[i].equals(Dotation.EQUIPE);
                String t = Dotation.ARTICLES[i] + "\n" + (eq ? "Déjà équipé" : "Perçu le " + s.art[i]);
                if (i == 0 && !s.gilet.isEmpty()) t += "\n" + s.gilet;
                TextView tv = text("✔  " + t, 15, false);
                tv.setBackgroundColor(eq ? 0xFFDDEBF7 : 0xFFDFF5E1);
                tv.setPadding(dp(10), dp(8), dp(10), dp(8));
                margin(tv, 8);
                root.addView(tv);
                CheckBox again = new CheckBox(this);
                again.setText("Remettre à nouveau (remplace : " + s.art[i] + ")");
                again.setTextSize(13);
                again.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        checked[idx] = on;
                    }
                });
                root.addView(again);
            } else {
                CheckBox cb = new CheckBox(this);
                cb.setText(Dotation.ARTICLES[i] + "\n" + s.reference(i));
                cb.setTextSize(16);
                cb.setBackgroundColor(0xFFFFF0E0);
                cb.setPadding(dp(8), dp(8), dp(8), dp(8));
                cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        checked[idx] = on;
                    }
                });
                margin(cb, 8);
                root.addView(cb);
            }
            if (i == 0) {
                serialEt = new EditText(this);
                serialEt.setHint("N° de série du gilet");
                serialEt.setText(s.serie);
                serialEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                root.addView(serialEt);
            }
        }

        TextView dl = text("Date de remise", 15, true);
        margin(dl, 14);
        root.addView(dl);
        dateBtn = button(Dotation.formatDate(pickedDate), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                new DatePickerDialog(MainActivity.this, new DatePickerDialog.OnDateSetListener() {
                    @Override
                    public void onDateSet(DatePicker p, int y, int m, int d) {
                        pickedDate = LocalDate.of(y, m + 1, d);
                        dateBtn.setText(Dotation.formatDate(pickedDate));
                    }
                }, pickedDate.getYear(), pickedDate.getMonthValue() - 1, pickedDate.getDayOfMonth()).show();
            }
        });
        root.addView(dateBtn);

        TextView sl = text("Signature de l'élève", 15, true);
        margin(sl, 14);
        root.addView(sl);
        sigView = new SignatureView(this);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220));
        sp.topMargin = dp(4);
        root.addView(sigView, sp);
        root.addView(button("Effacer la signature", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sigView.clear();
            }
        }));
        Button ok = button("VALIDER LA REMISE", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                validate();
            }
        });
        ok.setTypeface(Typeface.DEFAULT_BOLD);
        margin(ok, 14);
        root.addView(ok);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    private void validate() {
        final Dotation.Student s = curStudent;
        boolean any = false;
        for (boolean c : checked) if (c) any = true;
        String serial = serialEt.getText().toString().trim();
        boolean serialChanged = !serial.equals(s.serie);

        if (checked[0] && serial.isEmpty()) {
            toast("Saisir le n° de série du gilet avant de valider.");
            return;
        }
        if (!serial.isEmpty() && serialChanged && dot.serialUsedByOther(serial, s)) {
            alert("N° de série déjà attribué", "Le n° « " + serial + " » est déjà enregistré pour un autre élève.");
            return;
        }
        if (!any && !serialChanged) {
            toast("Rien à enregistrer : cocher au moins un article.");
            return;
        }
        if (any && sigView.isEmpty()) {
            toast("La signature de l'élève est nécessaire.");
            return;
        }

        final boolean[] chk = checked.clone();
        final LocalDate date = pickedDate;
        final String ser = serialChanged ? serial : null;
        final boolean doSign = any;
        final Bitmap bmp = any ? sigView.toBitmap() : null;
        final ProgressDialog pd = ProgressDialog.show(this, "", "Enregistrement dans le tableur…", true, false);

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String msg = "Remise enregistrée." + backupOncePerDay();
                    dot.deliver(s, chk, date, ser, doSign);
                    byte[] out = book.save();
                    writeToUri(out);
                    verifyWritten();
                    if (bmp != null) {
                        try {
                            String time = new SimpleDateFormat("HH:mm", Locale.FRANCE).format(new Date());
                            String hm = new SimpleDateFormat("HHmm", Locale.FRANCE).format(new Date());
                            byte[] pdf = PdfRecap.build(s, chk, date, time, bmp);
                            String fname = ascii("S" + s.section + "_" + s.nom + "_" + s.prenom + "_" + hm) + ".pdf";
                            msg += "\nPDF : " + saveOutput(pdf, folderName(date), fname, "application/pdf");
                        } catch (Exception pe) {
                            msg += "\nATTENTION : le PDF n'a pas pu être créé (" + pe.getMessage() + "). Le tableur, lui, est à jour.";
                        }
                    }
                    final String fmsg = msg;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            pd.dismiss();
                            toast(fmsg);
                            showStudent();   // rafraîchit la fiche (articles perçus, signature vierge)
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            pd.dismiss();
                            alert("Échec de l'enregistrement", String.valueOf(e.getMessage())
                                + "\n\nLe tableur va être rechargé depuis le fichier.");
                            loadFile();
                        }
                    });
                }
            }
        }).start();
    }

    // ------------------------------------------------------------------ écran : prise de mesures

    private void refreshMeasureButtons() {
        bSexe.setText("Sexe : " + (mSexe.isEmpty() ? "— à choisir —" : mSexe));
        bTaille.setText("Ceinturon : " + (mTaille.isEmpty() ? "— à choisir —" : mTaille));
        bGilet.setText("Gilet : " + (mGilet.isEmpty() ? "— à choisir —" : mGilet));
        bLat.setText("Latéralité : " + (mLat.isEmpty() ? "— à choisir —" : mLat));
    }

    private void showMeasures(final Dotation.Student s) {
        screen = S_MEAS;
        mSexe = s.sexe;
        mTaille = s.taille;
        mGilet = s.gilet;
        mLat = s.lat;
        mFlag = s.flag.equalsIgnoreCase("Oui");
        for (int i = 0; i < 6; i++) mEquipe[i] = Dotation.EQUIPE.equals(s.art[i]);

        LinearLayout root = vbox();
        root.addView(studentBar());
        TextView name = text(s.label(), 24, true);
        margin(name, 6);
        root.addView(name);
        root.addView(text("Section " + s.section + "  —  prise de mesures", 14, false));

        bSexe = button("", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                choose("Sexe", dot.sexes, new Setter() {
                    @Override
                    public void set(String val) {
                        mSexe = val;
                        // le gilet doit correspondre au sexe : on l'efface s'il n'est plus dans la liste
                        List<String> allowed = mSexe.equals("Femme") ? dot.gilF : (mSexe.equals("Homme") ? dot.gilM : null);
                        if (allowed != null && !mGilet.isEmpty() && !allowed.contains(mGilet)) {
                            mGilet = "";
                            toast("Gilet effacé : à choisir de nouveau pour ce sexe.");
                        }
                        refreshMeasureButtons();
                    }
                });
            }
        });
        bTaille = button("", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                choose("Ceinturon", dot.belts, new Setter() {
                    @Override
                    public void set(String val) {
                        mTaille = val;
                        refreshMeasureButtons();
                    }
                });
            }
        });
        bGilet = button("", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mSexe.isEmpty()) {
                    toast("Choisir d'abord le sexe : la liste des gilets en dépend.");
                    return;
                }
                choose("Gilet pare-balles (" + mSexe + ")", mSexe.equals("Femme") ? dot.gilF : dot.gilM, new Setter() {
                    @Override
                    public void set(String val) {
                        mGilet = val;
                        refreshMeasureButtons();
                    }
                });
            }
        });
        bLat = button("", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                choose("Latéralité", dot.lats, new Setter() {
                    @Override
                    public void set(String val) {
                        mLat = val;
                        refreshMeasureButtons();
                    }
                });
            }
        });
        for (Button b : new Button[]{bSexe, bTaille, bGilet, bLat}) {
            b.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
            margin(b, 8);
            root.addView(b);
        }
        refreshMeasureButtons();

        TextView eqt = text("Équipements déjà détenus à l'arrivée", 16, true);
        margin(eqt, 18);
        root.addView(eqt);
        root.addView(text("(ancien policier adjoint, réserviste, gendarme auxiliaire…) : cocher les articles que l'élève possède déjà.", 12, false));
        for (int i = 0; i < 6; i++) {
            final int idx = i;
            CheckBox cb = new CheckBox(this);
            cb.setText(Dotation.ARTICLES[i]);
            cb.setTextSize(15);
            boolean received = !s.art[i].isEmpty() && !s.art[i].equals(Dotation.EQUIPE);
            if (received) {
                cb.setText(Dotation.ARTICLES[i] + "  (perçu le " + s.art[i] + ")");
                cb.setEnabled(false);
            } else {
                cb.setChecked(mEquipe[i]);
                cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean on) {
                        mEquipe[idx] = on;
                    }
                });
            }
            root.addView(cb);
        }
        Button save = button("ENREGISTRER LES MESURES", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveMeasures();
            }
        });
        save.setTypeface(Typeface.DEFAULT_BOLD);
        margin(save, 18);
        root.addView(save);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    private void saveMeasures() {
        final Dotation.Student s = curStudent;
        if (!hasPending()) {
            toast("Aucune modification à enregistrer.");
            return;
        }
        if (mSexe.equals("Femme") && mGilet.contains("MASC") || mSexe.equals("Homme") && mGilet.contains("MININ")) {
            alert("Gilet non conforme au sexe", "Le gilet choisi ne correspond pas au sexe de l'élève.");
            return;
        }
        final String sexe = mSexe, taille = mTaille, gilet = mGilet, lat = mLat;
        final boolean[] eq = mEquipe.clone();
        final boolean flag = mFlag;
        final ProgressDialog pd = ProgressDialog.show(this, "", "Enregistrement dans le tableur…", true, false);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String msg = "Mesures enregistrées." + backupOncePerDay();
                    dot.saveMeasures(s, sexe, taille, gilet, lat, eq, flag);
                    byte[] out = book.save();
                    writeToUri(out);
                    verifyWritten();
                    final String fmsg = msg;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            pd.dismiss();
                            toast(fmsg);
                            showStudent();
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            pd.dismiss();
                            alert("Échec de l'enregistrement", String.valueOf(e.getMessage())
                                + "\n\nLe tableur va être rechargé depuis le fichier.");
                            loadFile();
                        }
                    });
                }
            }
        }).start();
    }
}
