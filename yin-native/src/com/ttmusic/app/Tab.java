package com.ttmusic.app;

import android.view.View;

public abstract class Tab {
    protected final MainActivity a;
    protected View root;

    protected Tab(MainActivity a) {
        this.a = a;
    }

    public View getView() {
        return root;
    }

    public void onShow() {
    }

    /** 返回 true 表示该 Tab 已消费返回键（如关闭二级页面） */
    public boolean onBack() {
        return false;
    }
}
