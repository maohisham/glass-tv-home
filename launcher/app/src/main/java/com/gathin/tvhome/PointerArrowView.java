package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/**
 * The pointer: an arrow cursor, light and translucent with a thin dark outline so it shows on bright and dark
 * screens. Its tip is the top-left corner, inset by {@link #tipInset()}.
 */
final class PointerArrowView extends View {
    static final float WIDTH_DP = 20;
    static final float HEIGHT_DP = 30;
    private static final float OUTLINE_DP = 1.5f;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private final float inset;

    PointerArrowView(Context ctx) {
        super(ctx);
        float dp = ctx.getResources().getDisplayMetrics().density;
        float stroke = OUTLINE_DP * dp;
        inset = stroke / 2f;
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xB3FFFFFF); // white, 70% opaque
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(stroke);
        outline.setStrokeJoin(Paint.Join.ROUND);
        outline.setColor(0xCC000000); // black, 80% opaque
        float w = WIDTH_DP * dp - stroke;
        float h = HEIGHT_DP * dp - stroke;
        float o = inset;
        arrow.moveTo(o, o);
        arrow.lineTo(o, o + h * 0.84f);
        arrow.lineTo(o + w * 0.24f, o + h * 0.66f);
        arrow.lineTo(o + w * 0.43f, o + h);
        arrow.lineTo(o + w * 0.60f, o + h * 0.92f);
        arrow.lineTo(o + w * 0.42f, o + h * 0.60f);
        arrow.lineTo(o + w * 0.74f, o + h * 0.60f);
        arrow.close();
    }

    /** How far the tip is in from the view's top-left corner, in pixels. */
    int tipInset() {
        return Math.round(inset);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawPath(arrow, fill);
        canvas.drawPath(arrow, outline);
    }
}
