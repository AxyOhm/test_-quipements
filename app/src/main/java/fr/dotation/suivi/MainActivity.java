package fr.dotation.suivi;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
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
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int REQ_PICK = 1;

    private SharedPreferences prefs;
    private Uri fileUri;
    private XlsxBook book;
    private Dotation dot;
    private boolean backedUp = false;
    private String status = "";

    private int screen = 0; // 0 accueil, 1 liste d'une section, 2 fiche élève
    private int curSection = 1;
    private Dotation.Student curStudent;

    // état de la fiche élève
    private boolean[] checked = new boolean[6];
    private LocalDate pickedDate = LocalDate.now();
    private EditText serialEt;
    private SignatureView sigView;
    private Button dateBtn;

    // ------------------------------------------------------------------ cycle de vie

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("dotation", Context.MODE_PRIVATE);
        String s = prefs.getString("uri", null);
        if (s != null) fileUri = Uri.parse(s);
        showHome();
        if (fileUri != null) loadFile();
    }

    @Override
    public void onBackPressed() {
        if (screen == 2) showList(curSection);
        else if (screen == 1) showHome();
        else super.onBackPressed();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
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

    // ------------------------------------------------------------------ chargement / écriture du fichier

    private void pickFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream"});
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQ_PICK);
    }

    private void loadFile() {
        status = "Chargement du tableur…";
        dot = null;
        book = null;
        if (screen == 0) showHome();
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
                            backedUp = false;
                            status = "";
                            showHome();
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            status = "Échec du chargement.";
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

    private void backupOnce() throws Exception {
        if (backedUp) return;
        File dir = new File(baseDir(), "sauvegardes");
        dir.mkdirs();
        String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.FRANCE).format(new Date());
        FileOutputStream fo = new FileOutputStream(new File(dir, "avant_" + stamp + ".xlsx"));
        try {
            fo.write(book.originalBytes());
        } finally {
            fo.close();
        }
        backedUp = true;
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

    private void saveSignature(Dotation.Student s, LocalDate date, Bitmap bmp) throws Exception {
        File dir = new File(baseDir(), "signatures");
        dir.mkdirs();
        String stamp = new SimpleDateFormat("HHmmss", Locale.FRANCE).format(new Date());
        String name = ("S" + s.section + "_" + s.nom + "_" + s.prenom + "_" + date + "_" + stamp + ".png")
            .replaceAll("[^A-Za-z0-9_.-]", "_");
        FileOutputStream fo = new FileOutputStream(new File(dir, name));
        try {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fo);
        } finally {
            fo.close();
        }
    }

    // ------------------------------------------------------------------ écran 0 : accueil

    private void showHome() {
        screen = 0;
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

    // ------------------------------------------------------------------ écran 1 : liste d'une section

    private void showList(int sec) {
        screen = 1;
        curSection = sec;
        final List<Dotation.Student> all = dot.sections.get(sec - 1);
        final List<Dotation.Student> shown = new ArrayList<Dotation.Student>(all);

        LinearLayout root = vbox();
        root.addView(button("← Sections", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showHome();
            }
        }));
        TextView title = text("Section " + sec, 22, true);
        margin(title, 6);
        root.addView(title);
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
                String st = cov == 6 ? "Dotation complète" : cov + "/6 — manque : " + s.missing();
                row.addView(text(st, 13, false));
                return row;
            }
        };
        lv.setAdapter(adapter);
        lv.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> p, View v, int pos, long id) {
                showDetail(shown.get(pos));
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

    // ------------------------------------------------------------------ écran 2 : fiche élève / remise

    private void showDetail(final Dotation.Student s) {
        screen = 2;
        curStudent = s;
        checked = new boolean[6];
        pickedDate = LocalDate.now();

        LinearLayout root = vbox();
        root.addView(button("← Liste", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showList(curSection);
            }
        }));
        TextView name = text(s.label(), 24, true);
        margin(name, 6);
        root.addView(name);
        String sub = "Section " + s.section + (s.sexe.isEmpty() ? "" : "  —  " + s.sexe)
            + (s.flag.equalsIgnoreCase("Oui") ? "  —  arrivé déjà équipé en partie" : "");
        root.addView(text(sub, 14, false));

        for (int i = 0; i < 6; i++) {
            final int idx = i;
            if (!s.art[i].isEmpty()) {
                String t = Dotation.ARTICLES[i] + "\n" + (s.art[i].equals(Dotation.EQUIPE) ? "Déjà équipé" : "Perçu le " + s.art[i]);
                if (i == 0 && !s.gilet.isEmpty()) t += "\n" + s.gilet;
                TextView tv = text("✔  " + t, 15, false);
                tv.setBackgroundColor(s.art[i].equals(Dotation.EQUIPE) ? 0xFFDDEBF7 : 0xFFDFF5E1);
                tv.setPadding(dp(10), dp(8), dp(10), dp(8));
                margin(tv, 8);
                root.addView(tv);
            } else {
                CheckBox cb = new CheckBox(this);
                cb.setText(Dotation.ARTICLES[i] + "\n" + s.reference(i));
                cb.setTextSize(16);
                cb.setBackgroundColor(0xFFFFF0E0);
                cb.setPadding(dp(8), dp(8), dp(8), dp(8));
                cb.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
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
                    public void onDateSet(android.widget.DatePicker p, int y, int m, int d) {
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
                    if (bmp != null) saveSignature(s, date, bmp);
                    backupOnce();
                    dot.deliver(s, chk, date, ser, doSign);
                    byte[] out = book.save();
                    writeToUri(out);
                    verifyWritten();
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            pd.dismiss();
                            toast("Remise enregistrée.");
                            showList(curSection);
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
