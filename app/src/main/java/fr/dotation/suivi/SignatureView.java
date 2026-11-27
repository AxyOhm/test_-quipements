package fr.dotation.suivi;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

/** Zone de signature au doigt. */
public class SignatureView extends View {
    private final Path path = new Path();
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint guide = new Paint();
    private boolean empty = true;

    public SignatureView(Context ctx) {
        super(ctx);
        ink.setColor(Color.BLACK);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(6f);
        ink.setStrokeJoin(Paint.Join.ROUND);
        ink.setStrokeCap(Paint.Cap.ROUND);
        guide.setColor(0xFFBBBBBB);
        guide.setStrokeWidth(2f);
        setBackgroundColor(Color.WHITE);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float y = getHeight() * 0.78f;
        canvas.drawLine(getWidth() * 0.05f, y, getWidth() * 0.95f, y, guide);
        canvas.drawPath(path, ink);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                path.moveTo(x, y);
                path.lineTo(x + 0.1f, y + 0.1f);
                empty = false;
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                path.lineTo(x, y);
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    public boolean isEmpty() {
        return empty;
    }

    public void clear() {
        path.reset();
        empty = true;
        invalidate();
    }

    public Bitmap toBitmap() {
        int w = Math.max(getWidth(), 1), h = Math.max(getHeight(), 1);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(Color.WHITE);
        c.drawPath(path, ink);
        return bmp;
    }
}
