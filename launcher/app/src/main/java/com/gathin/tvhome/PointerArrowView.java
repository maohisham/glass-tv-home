package com.gathin.tvhome;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.CornerPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

/**
 * The pointer: an arrow cursor in the launcher's glass look: a soft translucent fill that fades from lighter at
 * the top to clearer at the bottom, a light rim, and a faint dark edge and soft shadow so it still shows on
 * bright screens. Its tip is {@link #tipInset()} in from the view's top-left corner.
 */
final class PointerArrowView extends View {
    /** The arrow itself; the view is {@link #PAD_DP} bigger on every side, for the shadow. */
    static final float WIDTH_DP = 20;
    static final float HEIGHT_DP = 30;
    static final float PAD_DP = 5;
    private static final float RIM_DP = 1.25f;

    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private final float dp;
    private final float inset;

    PointerArrowView(Context ctx, PointerSettings settings) {
        super(ctx);
        // Size scales the whole arrow; opacity fades all of it, shadow included.
        dp = ctx.getResources().getDisplayMetrics().density * settings.size / 100f;
        setAlpha(settings.opacity / 100f);
        float pad = PAD_DP * dp;
        float rimW = RIM_DP * dp;
        inset = pad + rimW / 2f;
        setLayerType(LAYER_TYPE_SOFTWARE, null); // the soft shadow needs a software layer

        float w = WIDTH_DP * dp - rimW;
        float h = HEIGHT_DP * dp - rimW;
        float o = inset;
        arrow.moveTo(o, o);
        arrow.lineTo(o, o + h * 0.84f);
        arrow.lineTo(o + w * 0.24f, o + h * 0.66f);
        arrow.lineTo(o + w * 0.43f, o + h);
        arrow.lineTo(o + w * 0.60f, o + h * 0.92f);
        arrow.lineTo(o + w * 0.42f, o + h * 0.60f);
        arrow.lineTo(o + w * 0.74f, o + h * 0.60f);
        arrow.close();
        CornerPathEffect soft = new CornerPathEffect(1.5f * dp);

        shadow.setStyle(Paint.Style.FILL_AND_STROKE);
        shadow.setStrokeWidth(rimW);
        shadow.setColor(0x80000000);
        shadow.setMaskFilter(new BlurMaskFilter(2.5f * dp, BlurMaskFilter.Blur.NORMAL));
        shadow.setPathEffect(soft);

        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(rimW + 1.5f * dp);
        edge.setStrokeJoin(Paint.Join.ROUND);
        edge.setColor(0x33000000);
        edge.setPathEffect(soft);

        fill.setStyle(Paint.Style.FILL);
        fill.setPathEffect(soft);
        fill.setShader(new LinearGradient(0, pad, 0, pad + HEIGHT_DP * dp,
                0xA6FFFFFF, 0x4DDCE6F5, Shader.TileMode.CLAMP));

        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(rimW);
        rim.setStrokeJoin(Paint.Join.ROUND);
        rim.setPathEffect(soft);
        rim.setShader(new LinearGradient(0, pad, 0, pad + HEIGHT_DP * dp,
                0xF2FFFFFF, 0x80FFFFFF, Shader.TileMode.CLAMP));
    }

    /** Pixels the whole view is wide and high. */
    int widthPx() {
        return Math.round((WIDTH_DP + 2 * PAD_DP) * dp);
    }

    int heightPx() {
        return Math.round((HEIGHT_DP + 2 * PAD_DP) * dp);
    }

    /** How far the tip is in from the view's top-left corner, in pixels. */
    int tipInset() {
        return Math.round(inset);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.save();
        canvas.translate(0, 1.5f * dp);
        canvas.drawPath(arrow, shadow);
        canvas.restore();
        canvas.drawPath(arrow, edge);
        canvas.drawPath(arrow, fill);
        canvas.drawPath(arrow, rim);
    }
}
