package com.ttmusic.app;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

public class FlowLayout extends ViewGroup {
    private int hGap = 0;
    private int vGap = 0;

    public FlowLayout(Context context) {
        super(context);
    }

    public FlowLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void setGaps(int hGapPx, int vGapPx) {
        this.hGap = hGapPx;
        this.vGap = vGapPx;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int maxWidth = widthMode == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE : widthSize - getPaddingLeft() - getPaddingRight();
        int x = 0, y = 0, rowHeight = 0;
        int count = getChildCount();
        for (int i = 0; i < count; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            measureChild(child, widthMeasureSpec, heightMeasureSpec);
            int cw = child.getMeasuredWidth();
            int ch = child.getMeasuredHeight();
            if (x > 0 && x + cw > maxWidth) {
                x = 0;
                y += rowHeight + vGap;
                rowHeight = 0;
            }
            x += cw + hGap;
            if (ch > rowHeight) rowHeight = ch;
        }
        int totalH = y + rowHeight + getPaddingTop() + getPaddingBottom();
        int totalW = widthMode == MeasureSpec.UNSPECIFIED ? Math.min(maxWidth, x + getPaddingLeft() + getPaddingRight()) : widthSize;
        setMeasuredDimension(totalW, totalH);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int maxWidth = r - l - getPaddingLeft() - getPaddingRight();
        int x = 0, y = getPaddingTop(), rowHeight = 0;
        int count = getChildCount();
        for (int i = 0; i < count; i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            int cw = child.getMeasuredWidth();
            int ch = child.getMeasuredHeight();
            if (x > 0 && x + cw > maxWidth) {
                x = 0;
                y += rowHeight + vGap;
                rowHeight = 0;
            }
            int left = getPaddingLeft() + x;
            child.layout(left, y, left + cw, y + ch);
            x += cw + hGap;
            if (ch > rowHeight) rowHeight = ch;
        }
    }
}
