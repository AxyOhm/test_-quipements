package fr.dotation.suivi;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Décharge PDF d'une séance de remise : élève, date, équipements perçus, signature. */
public class PdfRecap {
    private static final int W = 595, H = 842, M = 40;

    private static Paint paint(float size, boolean bold, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(size);
        p.setColor(color);
        p.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        return p;
    }

    /** Découpe un texte en lignes de largeur maximale maxW. */
    private static List<String> wrap(String text, Paint p, float maxW) {
        List<String> lines = new ArrayList<String>();
        StringBuilder cur = new StringBuilder();
        for (String word : text.split(" ")) {
            String test = cur.length() == 0 ? word : cur + " " + word;
            if (p.measureText(test) > maxW && cur.length() > 0) {
                lines.add(cur.toString());
                cur = new StringBuilder(word);
            } else {
                cur = new StringBuilder(test);
            }
        }
        if (cur.length() > 0) lines.add(cur.toString());
        return lines;
    }

    /**
     * @param items  articles remis pendant la séance (indices dans Dotation.ARTICLES)
     * @param serial n° de série du gilet (peut être vide)
     */
    public static byte[] build(Dotation.Student s, boolean[] items, LocalDate date, String time, Bitmap sig) throws Exception {
        PdfDocument doc = new PdfDocument();
        PdfDocument.Page page = doc.startPage(new PdfDocument.PageInfo.Builder(W, H, 1).create());
        Canvas c = page.getCanvas();

        Paint title = paint(18, true, Color.BLACK);
        Paint bold14 = paint(14, true, Color.BLACK);
        Paint body = paint(12, false, Color.BLACK);
        Paint bold12 = paint(12, true, Color.BLACK);
        Paint small = paint(10, false, 0xFF666666);
        Paint white = paint(12, true, Color.WHITE);
        Paint line = new Paint();
        line.setColor(0xFFBBBBBB);
        line.setStrokeWidth(1f);

        // titre
        c.drawText("DÉCHARGE DE PERCEPTION D'ÉQUIPEMENTS", M, 62, title);
        Paint red = new Paint();
        red.setColor(0xFFFF3333);
        c.drawRect(M, 70, W - M, 73, red);

        // identité
        c.drawText("Élève : " + s.label(), M, 105, bold14);
        c.drawText("Section : " + s.section, M, 127, body);
        c.drawText("Date de remise : " + Dotation.formatDate(date) + "   à   " + time, M, 147, body);

        // tableau
        float y = 175;
        Paint head = new Paint();
        head.setColor(Color.BLACK);
        c.drawRect(M, y, W - M, y + 24, head);
        c.drawText("Équipement", M + 8, y + 16, white);
        c.drawText("Désignation / n° de série", 230, y + 16, white);
        y += 24;
        float colW = W - M - 8 - 230;
        for (int i = 0; i < 6; i++) {
            if (!items[i]) continue;
            List<String> des = wrap(s.reference(i), body, colW);
            if (i == 0 && !s.serie.isEmpty()) des.add("N° de série : " + s.serie);
            float rowH = Math.max(28, 12 + 15 * des.size());
            c.drawText(Dotation.ARTICLES[i], M + 8, y + 18, bold12);
            float ty = y + 18;
            for (String d : des) {
                c.drawText(d, 230, ty, body);
                ty += 15;
            }
            y += rowH;
            c.drawLine(M, y, W - M, y, line);
        }

        // attestation
        y += 34;
        String att = "Je soussigné(e) " + s.label() + ", reconnais avoir perçu ce jour les équipements ci-dessus.";
        for (String l : wrap(att, body, W - 2 * M)) {
            c.drawText(l, M, y, body);
            y += 17;
        }

        // signature
        y += 18;
        c.drawText("Signature de l'élève :", M, y, bold12);
        y += 8;
        float boxW = 280;
        float boxH = 120;
        if (sig != null && sig.getWidth() > 0) boxH = Math.min(140, boxW * sig.getHeight() / sig.getWidth());
        Paint border = new Paint();
        border.setStyle(Paint.Style.STROKE);
        border.setColor(0xFF999999);
        border.setStrokeWidth(1f);
        c.drawRect(M, y, M + boxW, y + boxH, border);
        if (sig != null) c.drawBitmap(sig, null, new RectF(M + 1, y + 1, M + boxW - 1, y + boxH - 1), new Paint(Paint.FILTER_BITMAP_FLAG));

        // pied de page
        c.drawText("Document généré par l'application Suivi dotation le " + Dotation.formatDate(date) + " à " + time
            + " — signature recueillie sur écran tactile.", M, H - 36, small);

        doc.finishPage(page);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        doc.writeTo(bos);
        doc.close();
        return bos.toByteArray();
    }
}
