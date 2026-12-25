package com.ttmusic.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

/** Android View port of Enji's playback backdrop and chart card composition. */
final class EnjiSurfaces {
    static final int ACCENT = 0xFFFFFFFF;
    private static final int[][] CHARTS = {
            {0xFF086B64, 0xFF153548}, {0xFF8159BE, 0xFF40327F},
            {0xFFBD5A38, 0xFF812C3D}, {0xFF93244C, 0xFFBC364C},
            {0xFF315879, 0xFF527697}, {0xFF3E6640, 0xFF588247},
    };

    private EnjiSurfaces() {}

    // Enji layers canvas, blurred artwork, then a dark scrim. A tiny filtered
    // texture provides the same soft color fields on API 26 without GPU blur.
    static Drawable artwork(Context context, Bitmap image, boolean flat) {
        if (flat || image == null || image.isRecycled()) {
            return new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{0xFF164549, 0xFF15282F, 0xFF0C1419});
        }
        Bitmap small = Bitmap.createScaledBitmap(image, 5, 5, true);
        BitmapDrawable wash = new BitmapDrawable(context.getResources(), small);
        wash.setGravity(Gravity.FILL);
        wash.setFilterBitmap(true);
        return new LayerDrawable(new Drawable[]{new ColorDrawable(0xFF242831), wash,
                new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                        new int[]{0xAD101D22, 0xC20E1C22, 0xF30C1519})});
    }

    static TextView chart(Context c, String name, int index) {
        int[] shades = CHARTS[index % CHARTS.length];
        TextView art = new TextView(c) {
            private final Paint shape = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Path wave = new Path();

            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int width = MeasureSpec.getSize(widthSpec);
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY));
            }

            @Override protected void onDraw(Canvas c) {
                c.save();
                c.scale(getWidth() / 100f, getHeight() / 100f);
                shape.setStyle(Paint.Style.STROKE);
                shape.setStrokeWidth(.65f);
                shape.setColor(0x66FFFFFF);
                for (int k=0;k<18;k++) {
                    if(index%3==0) {
                        c.drawCircle(82,101,19+k*2.8f,shape);
                    } else if(index%3==1) {
                        wave.reset();
                        wave.moveTo(-5,56+k*2.4f);
                        wave.cubicTo(46,44+k*2.7f,42,113+k*2,105,33+k*3);
                        c.drawPath(wave,shape);
                    } else {
                        c.drawRoundRect(6+k*5,70+(float)Math.sin(k*.7)*18,8+k*5,108,1,1,shape);
                    }
                }
                shape.setStyle(Paint.Style.FILL);
                shape.setTextSize(6);
                shape.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                shape.setColor(0xE0FFFFFF);
                c.drawText("YIN   /   CHARTS",9,16,shape);
                c.restore();
                super.onDraw(c);
            }
        };
        GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, shades);
        fill.setCornerRadius(Ui.dp(c, 12));
        art.setBackground(fill);
        art.setClipToOutline(true);
        art.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        art.setText(name);
        art.setTextColor(Color.WHITE);
        art.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        art.setTextSize(22);
        art.setAutoSizeTextTypeUniformWithConfiguration(14, 26, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        art.setMaxLines(2);
        art.setPadding(Ui.dp(c, 15), Ui.dp(c, 4), Ui.dp(c, 10), Ui.dp(c, 19));
        art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return art;
    }
}
