package edu.tntech.ds3870.rsvpreaders;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

final class FocusColorWheel extends View {
    interface Listener {
        void onColorSelected(int color);
    }

    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint markerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF wheelBounds = new RectF();
    private final Listener listener;
    private Bitmap wheel;
    private int selectedColor;
    private float centerX;
    private float centerY;
    private float radius;

    FocusColorWheel(Context context, int initialColor, Listener listener) {
        super(context);
        this.listener = listener;
        selectedColor = initialColor;
        setContentDescription("Focus letter color wheel");
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(dp(2));
        ringPaint.setColor(0xff91a275);
        markerPaint.setStyle(Paint.Style.STROKE);
        markerPaint.setStrokeWidth(dp(3));
        markerPaint.setColor(0xfff4e5c4);
    }

    void setColor(int color) {
        selectedColor = color;
        invalidate();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int preferred = Math.round(dp(220));
        int width = resolveSize(preferred, widthSpec);
        int height = resolveSize(preferred, heightSpec);
        int diameter = Math.min(width, height);
        setMeasuredDimension(diameter, diameter);
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        centerX = width / 2f;
        centerY = height / 2f;
        radius = Math.min(width, height) / 2f - dp(8);
        wheelBounds.set(centerX - radius, centerY - radius, centerX + radius, centerY + radius);
        makeWheel(Math.max(1, Math.round(radius * 2)));
    }

    private void makeWheel(int diameter) {
        if (wheel != null) wheel.recycle();
        wheel = Bitmap.createBitmap(diameter, diameter, Bitmap.Config.ARGB_8888);
        int[] pixels = new int[diameter * diameter];
        float center = (diameter - 1) / 2f;
        float maxRadius = Math.max(1f, center);
        float[] hsv = new float[]{0f, 0f, 1f};
        for (int y = 0; y < diameter; y++) {
            float dy = center - y;
            for (int x = 0; x < diameter; x++) {
                float dx = x - center;
                float distance = (float) Math.sqrt(dx * dx + dy * dy);
                if (distance > maxRadius) continue;
                hsv[0] = (float) Math.toDegrees(Math.atan2(dy, dx));
                if (hsv[0] < 0) hsv[0] += 360f;
                hsv[1] = distance / maxRadius;
                pixels[y * diameter + x] = Color.HSVToColor(hsv);
            }
        }
        wheel.setPixels(pixels, 0, diameter, 0, 0, diameter, diameter);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (wheel == null) return;
        canvas.drawBitmap(wheel, null, wheelBounds, bitmapPaint);
        canvas.drawCircle(centerX, centerY, radius, ringPaint);
        float[] hsv = new float[3];
        Color.colorToHSV(selectedColor, hsv);
        float markerRadius = radius * hsv[1];
        double angle = Math.toRadians(hsv[0]);
        float markerX = centerX + markerRadius * (float) Math.cos(angle);
        float markerY = centerY - markerRadius * (float) Math.sin(angle);
        float pointRadius = dp(8);
        markerPaint.setColor(0xff0a1916);
        canvas.drawCircle(markerX, markerY, pointRadius + dp(2), markerPaint);
        markerPaint.setColor(0xfff4e5c4);
        canvas.drawCircle(markerX, markerY, pointRadius, markerPaint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action != MotionEvent.ACTION_DOWN && action != MotionEvent.ACTION_MOVE
                && action != MotionEvent.ACTION_UP) return false;
        float dx = event.getX() - centerX;
        float dy = centerY - event.getY();
        float distance = (float) Math.sqrt(dx * dx + dy * dy);
        if (distance > radius) return action != MotionEvent.ACTION_DOWN;
        float hue = (float) Math.toDegrees(Math.atan2(dy, dx));
        if (hue < 0) hue += 360f;
        float saturation = Math.min(1f, distance / radius);
        selectedColor = Color.HSVToColor(new float[]{hue, saturation, 1f});
        setContentDescription("Focus letter color selected");
        invalidate();
        if (listener != null) listener.onColorSelected(selectedColor);
        return true;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
