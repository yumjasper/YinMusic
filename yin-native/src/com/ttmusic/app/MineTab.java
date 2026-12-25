package com.ttmusic.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public class MineTab extends Tab {
    private static final int REQ_PICK_SOURCE = 3001;

    private final ScrollView scroll;
    private final LinearLayout box;
    private final LinearLayout panes, library, settings;
    private TextView qualitySummary;

    void resize() {
        panes.setOrientation(LinearLayout.VERTICAL);
        library.setLayoutParams(Ui.match());
        settings.setLayoutParams(Ui.match());
    }

    private final LinearLayout accountCard;
    private final LinearLayout listsCard;
    private final EditText serverEdit;
    private final EditText adminEdit;
    private final TextView adminStatus;
    private final EditText importEdit;
    private final TextView importBtn;
    private final TextView uploadBtn;
    private final TextView sourcesStatus;
    private final LinearLayout sourceBox;
    private final LinearLayout qualityBox;
    private final TextView[] qualityChips = new TextView[4];
    private static final String[] QUALITY_CODES = {"128k", "320k", "flac", "flac24bit"};
    private static final String[] QUALITY_LABELS = {"标准 128k", "高品质 320k", "无损 FLAC", "Hi-Res 24bit"};

    private boolean listsLoading = false;
    private String listsErr = null;
    private boolean sourcesLoading = false;
    private boolean importBusy = false;
    private boolean uploadBusy = false;
    private boolean accountWasLogged = false;

    public MineTab(MainActivity a) {
        super(a);
        scroll = new ScrollView(a);
        Ui.pageClear(scroll);
        scroll.setFillViewport(true);
        box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.pageGutter(a),Ui.pageTop(a),Ui.pageGutter(a),Ui.pageBottom(a));
        scroll.addView(box, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---------------- 账号 ----------------
        if(android.os.Build.VERSION.SDK_INT>=28)box.setAccessibilityPaneTitle("我的");
        panes=Ui.row(a);
        panes.setGravity(Gravity.TOP);
        panes.setBaselineAligned(false);
        library=Ui.col(a);
        settings=Ui.col(a);
        final int accountInsertion=box.getChildCount();
        {
            // One continuous glass surface for every settings section; the account header is outside.
            // Together with floating mini + nav this is the third, not a stack of individual panels.
            LinearLayout settingsPanel=Ui.card(a);
            Ui.panel(settingsPanel,32,.08f,true);
            settingsPanel.setClipChildren(false);settingsPanel.setClipToPadding(false);settingsPanel.setClipToOutline(false);
            settingsPanel.addView(panes,Ui.match());box.addView(settingsPanel,Ui.match());
        }
        panes.addView(library);
        panes.addView(settings);
        resize();
        LinearLayout deviceCard=settingsSection();
        {
            deviceCard.addView(Ui.sectionTitle(a,"播放与设备"));
            LinearLayout.LayoutParams lp=Ui.match();lp.bottomMargin=Ui.dp(a,24);settings.addView(deviceCard,lp);
        }
        TextView carMode = Ui.button(a, CarUi.label(a), false);
        carMode.setOnClickListener(v -> CarUi.choose(a, () -> {
            a.getIntent().putExtra("ttmusic_open_mine", true);
            a.recreate();
        }));
        LinearLayout.LayoutParams carLp = Ui.match();
        carLp.bottomMargin=Ui.dp(a,8);
        (deviceCard).addView(carMode,carLp);
        if (CarUi.isEnabled(a)) {
            android.widget.Switch resume=new android.widget.Switch(a);
            resume.setText("切回应用时恢复播放");
            OlbyTypography.apply(resume,OlbyTypography.Role.BODY_LARGE,17);
            resume.setTextColor(Ui.TEXT);
            resume.setMinHeight(Ui.dp(a,64));
            resume.setChecked("on".equals(Prefs.get("resumeAfterSwitch","off")));
            resume.setOnCheckedChangeListener((v,on) -> Prefs.put("resumeAfterSwitch",on?"on":"off"));
            Ui.tintSwitch(resume);
            (deviceCard).addView(resume,Ui.match());
        }
        LinearLayout style=settingsSection();
        style.addView(Ui.sectionTitle(a,"外观与动效"));
        // Same two independent settings in both visual styles; selection never changes device/OEM theme.
        Runnable refreshAppearance=()->{a.getIntent().putExtra("ttmusic_open_mine",true);a.recreate();};
        TextView styleLabel=Ui.tv(a,"界面风格",15,Ui.TEXT,true);
        styleLabel.setPadding(0,Ui.dp(a,8),0,Ui.dp(a,8));style.addView(styleLabel,Ui.match());
        View skinSelector=Ui.segmented(a,SystemSkin.LABELS,SystemSkin.choice(),i->SystemSkin.selectStyle(i,refreshAppearance));
        skinSelector.setTag("system-skin");style.addView(skinSelector,Ui.match());
        TextView skinHint=Ui.tv(a,"液态玻璃使用透明光学折射，经典使用同布局的实体材质；切换不影响播放或资料库。",13,Ui.MUTED,false);
        skinHint.setPadding(0,Ui.dp(a,8),0,Ui.dp(a,16));style.addView(skinHint,Ui.match());skinHint.setVisibility(View.GONE);
        TextView appearanceLabel=Ui.tv(a,"昼夜外观",15,Ui.TEXT,true);
        appearanceLabel.setPadding(0,Ui.dp(a,8),0,Ui.dp(a,8));style.addView(appearanceLabel,Ui.match());
        View appearanceSelector=Ui.segmented(a,SystemSkin.APPEARANCE_LABELS,SystemSkin.appearanceChoice(),i->SystemSkin.selectAppearance(i,refreshAppearance));
        appearanceSelector.setTag("day-night-mode");style.addView(appearanceSelector,Ui.match());
        TextView current=Ui.tv(a,"当前："+SystemSkin.appearanceLabel(),13,Ui.MUTED,false);
        current.setPadding(0,Ui.dp(a,8),0,Ui.dp(a,10));style.addView(current,Ui.match());current.setVisibility(View.GONE);
        TextView scheme=Ui.button(a,"艺术风格 · "+Aura.NAMES[Aura.choice()],false);
        scheme.setTag("scheme");
        scheme.setOnClickListener(v->Aura.choose(a,()->scheme.setText("艺术风格 · "+Aura.NAMES[Aura.choice()])));
        style.addView(scheme,Ui.match());
        // Keep the old artistic preference in storage; it is no longer a third visible visual style.
        scheme.setVisibility(View.GONE);
        android.widget.Switch motion=new android.widget.Switch(a);
        motion.setText("播放动效");
        motion.setTextColor(Ui.TEXT);
        OlbyTypography.apply(motion,OlbyTypography.Role.BODY_LARGE,19);
        motion.setMinHeight(Ui.dp(a,Ui.target(a)));
        motion.setChecked(!"off".equals(Prefs.get("motion","on")));
        motion.setOnCheckedChangeListener((v,on)->Prefs.put("motion",on?"on":"off"));
        Ui.tintSwitch(motion);
        style.addView(motion,Ui.match());
        android.widget.Switch notificationLyrics=new android.widget.Switch(a);
        notificationLyrics.setText("通知栏歌词");
        notificationLyrics.setTextColor(Ui.TEXT);
        OlbyTypography.apply(notificationLyrics,OlbyTypography.Role.BODY_LARGE,19);
        notificationLyrics.setMinHeight(Ui.dp(a,Ui.target(a)));
        notificationLyrics.setChecked("on".equals(Prefs.get("notificationLyrics","off")));
        Ui.tintSwitch(notificationLyrics);
        notificationLyrics.setOnCheckedChangeListener((v,on)->{
            Prefs.put("notificationLyrics",on?"on":"off");
            if(PlayerService.instance!=null) PlayerService.instance.refreshNotificationLyrics();
        });
        (deviceCard).addView(notificationLyrics,Ui.match());
        accountCard=settingsSection();
        LinearLayout.LayoutParams clp=Ui.match();clp.bottomMargin=Ui.dp(a,16);
        box.addView(accountCard,accountInsertion,clp);
        {LinearLayout.LayoutParams lp=Ui.match();lp.bottomMargin=Ui.dp(a,24);library.addView(style,lp);}

        // ---------------- 我的音乐 ----------------
        listsCard=settingsSection();
        LinearLayout.LayoutParams llp = Ui.match();
        llp.bottomMargin=Ui.dp(a,24);
        library.addView(listsCard,llp);
        

        // ---------------- 服务器设置 ----------------
        LinearLayout serverCard=settingsSection();
        LinearLayout.LayoutParams slp = Ui.match();
        slp.bottomMargin=Ui.dp(a,24);
        settings.addView(serverCard, slp);
        serverCard.addView(Ui.sectionTitle(a, "服务器与管理员"));
        TextView sHint=Ui.tv(a,"连接到你的 TT-Music 服务。仅在需要时修改连接或验证管理员权限。",13,Ui.MUTED,false);
        sHint.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 8));
        serverCard.addView(sHint);
        addFieldLabel(serverCard,"服务器地址");
        LinearLayout serverRow=Ui.row(a);
        serverEdit = Ui.edit(a, "HTTP(S) URL");
        serverEdit.setText(Prefs.server());
        serverRow.addView(serverEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView saveServer = Ui.button(a,"保存",false);
        LinearLayout.LayoutParams sslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sslp.leftMargin = Ui.dp(a, 8);
        serverRow.addView(saveServer, sslp);
        serverCard.addView(serverRow);
        saveServer.setOnClickListener(v -> {
            String norm = Prefs.normalizeServer(serverEdit.getText().toString());
            String old = Prefs.server();
            try { YinAccountBridge.saveServer(norm); }
            catch (Exception e) { App.toast("请输入有效的服务器地址"); return; }
            serverEdit.setText(norm);
            serverEdit.setSelection(serverEdit.getText().length());
            a.hideKeyboard();
            App.toast("服务器地址已保存");
            if (!norm.equals(old)) {
                ListStore.data = null;
                rebuildAccount();
                refreshLists();
                refreshSources();
            }
        });

        addFieldLabel(serverCard,"管理员密码");
        LinearLayout adminRow=Ui.row(a);
        LinearLayout.LayoutParams arlp = Ui.match();
        arlp.topMargin = Ui.dp(a, 10);
        adminEdit=Ui.edit(a,"输入密码");
        adminEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        adminRow.addView(adminEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView verifyBtn = Ui.button(a,"验证",false);
        LinearLayout.LayoutParams vblp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vblp.leftMargin = Ui.dp(a, 8);
        adminRow.addView(verifyBtn, vblp);
        serverCard.addView(adminRow, arlp);
        verifyBtn.setOnClickListener(v -> verifyAdmin(verifyBtn));
        adminEdit.setOnEditorActionListener((v, actionId, event) -> {
            verifyAdmin(verifyBtn);
            return true;
        });

        LinearLayout adminStatusRow = Ui.row(a);
        LinearLayout.LayoutParams aslp = Ui.match();
        aslp.topMargin = Ui.dp(a, 8);
        adminStatus = Ui.tv(a, "", 12, Ui.MUTED, false);
        adminStatusRow.addView(adminStatus, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView clearAdmin = Ui.smallBtn(a, "清除验证", Ui.MUTED);
        adminStatusRow.addView(clearAdmin);
        clearAdmin.setOnClickListener(v -> {
            Prefs.remove("adminPass");
            updateAdminStatus();
            refreshSources();
            App.toast("已清除管理员验证状态");
        });
        serverCard.addView(adminStatusRow, aslp);

        // ---------------- 自定义音源 ----------------
        LinearLayout sourceCard=settingsSection();
        LinearLayout.LayoutParams sclp = Ui.match();
        sclp.bottomMargin=Ui.dp(a,24);
        settings.addView(sourceCard, sclp);
        sourceCard.addView(Ui.sectionTitle(a, "自定义音源"));
        TextView srcHint = Ui.tv(a, "与 LX Music 客户端音源脚本格式兼容。导入、启用或删除音源前需先验证管理员密码。", 12, Ui.MUTED, false);
        srcHint.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 8));
        sourceCard.addView(srcHint);

        addFieldLabel(sourceCard,"音源脚本链接");
        importEdit=Ui.edit(a,"https://…");
        importEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        sourceCard.addView(importEdit);
        LinearLayout srcBtnRow = Ui.row(a);
        LinearLayout.LayoutParams sbrlp = Ui.match();
        sbrlp.topMargin = Ui.dp(a, 8);
        importBtn = Ui.button(a,"链接导入",false);
        srcBtnRow.addView(importBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        uploadBtn=Ui.action(a,"上传文件",ActionColors.Role.OUTLINE,false);
        LinearLayout.LayoutParams ublp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ublp.leftMargin = Ui.dp(a, 8);
        srcBtnRow.addView(uploadBtn, ublp);
        TextView refreshSrc = Ui.button(a, "刷新", false);
        LinearLayout.LayoutParams rslp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rslp.leftMargin = Ui.dp(a, 8);
        srcBtnRow.addView(refreshSrc, rslp);
        for(int k=0;k<srcBtnRow.getChildCount();k++) {
            View v=srcBtnRow.getChildAt(k);
            v.setPadding(Ui.dp(a,4),0,Ui.dp(a,4),0);
            v.setMinimumWidth(Ui.dp(a,48));
        }
        sourceCard.addView(srcBtnRow, sbrlp);
        importBtn.setOnClickListener(v -> doImportUrl());
        uploadBtn.setOnClickListener(v -> pickScriptFile());
        refreshSrc.setOnClickListener(v -> refreshSources());

        sourcesStatus = Ui.tv(a, "", 12, Ui.MUTED, false);
        sourcesStatus.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 2));
        sourceCard.addView(sourcesStatus);
        sourceBox = new LinearLayout(a);
        sourceBox.setOrientation(LinearLayout.VERTICAL);
        sourceCard.addView(sourceBox, Ui.match());

        // ---------------- 音质偏好 ----------------
        LinearLayout qualityCard=settingsSection();
        LinearLayout.LayoutParams qlp = Ui.match();
        qlp.bottomMargin=Ui.dp(a,24);
        library.addView(qualityCard, qlp);
        qualityCard.addView(Ui.sectionTitle(a, "默认音质"));
        TextView qHint = Ui.tv(a, "播放时优先使用该音质，平台不支持时自动降级（单曲可在播放页临时切换）", 12, Ui.MUTED, false);
        qHint.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 8));
        qualityCard.addView(qHint);
        qualityBox = Ui.row(a);
        qualityBox.setOrientation(LinearLayout.VERTICAL);
        qualityCard.addView(qualityBox);
        buildQualityChips();

        // ---------------- 关于 ----------------
        LinearLayout aboutCard=settingsSection();
        settings.addView(aboutCard, Ui.match());
        aboutCard.addView(Ui.sectionTitle(a, "关于"));
        String installedVersion="";
        try{String v=a.getPackageManager().getPackageInfo(a.getPackageName(),0).versionName;
            if(v!=null&&!v.isEmpty())installedVersion=" v"+v;
        }catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
        {
            LinearLayout identity=Ui.row(a);identity.setGravity(Gravity.CENTER_VERTICAL);
            ImageView mark=new ImageView(a);mark.setImageResource(R.drawable.yin_music_symbol);mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams mlp=Ui.lp(Ui.dp(a,48),Ui.dp(a,48));mlp.rightMargin=Ui.dp(a,12);identity.addView(mark,mlp);
            LinearLayout labels=Ui.col(a);labels.addView(Ui.tv(a,"Yin Music",19,Ui.TEXT,true));labels.addView(Ui.tv(a,installedVersion.trim()+" · Android",13,Ui.MUTED,false));identity.addView(labels,Ui.lp(0,-2,1));
            LinearLayout.LayoutParams ilp=Ui.match();ilp.bottomMargin=Ui.dp(a,12);aboutCard.addView(identity,ilp);
        }
        TextView about=Ui.tv(a,("")
                + "后台服务：飞牛 NAS 上的 TT-Music 应用\n"
                + "支持：账号登录 · 五平台聚合搜索 · 排行榜 · 歌单广场 · 收藏与歌单同步 · 在线播放与歌词 · 歌曲/歌词下载 · 后台播放 · 自定义音源管理\n\n"
                + "音乐版权归各平台所有，音源脚本来自第三方，仅供个人学习交流，请支持正版音乐。", 12, Ui.MUTED, false);
        OlbyTypography.apply(about,OlbyTypography.Role.BODY_SMALL,15);
        about.setPadding(0, Ui.dp(a, 4), 0, 0);
        aboutCard.addView(about);
        TextView licenses = Ui.smallBtn(a, "开源许可证 · Enji", Ui.PRIMARY);
        licenses.setOnClickListener(v -> {
            try (java.util.Scanner scanner = new java.util.Scanner(
                    a.getResources().openRawResource(R.raw.enji_license), "UTF-8")) {
                scanner.useDelimiter("\\A");
                MusicDialog.neutral(a).setTitle("Enji · MIT")
                        .setMessage(scanner.hasNext() ? scanner.next() : "MIT License")
                        .setPositiveButton("关闭", null).show();
            }
        });
        aboutCard.addView(licenses, Ui.match());

        // Approved default screen: one concise account entry and one settings group.
        // Existing real editor/list/quality/source views are reparented, not recreated;
        // expansion preserves text, pending callbacks, scroll state and all original actions.
        LinearLayout accountDetails=Ui.col(a);accountDetails.setVisibility(View.GONE);
        detach(accountCard);accountDetails.addView(accountCard,Ui.match());
        detach(listsCard);accountDetails.addView(listsCard,Ui.match());
        detach(notificationLyrics);
        detach(deviceCard);accountDetails.addView(deviceCard,Ui.match());
        TextView statsBtn=Ui.button(a,"媒体库统计",false);statsBtn.setOnClickListener(v->a.showLibraryStats());accountDetails.addView(statsBtn,Ui.match());
        detach(aboutCard);accountDetails.addView(aboutCard,Ui.match());
        LinearLayout accountEntry=summaryRow("账户与资料库","person",null,()->toggle(accountDetails));
        box.addView(accountEntry,accountInsertion,Ui.match());
        box.addView(accountDetails,accountInsertion+1,Ui.match());

        detach(qualityCard);qualityCard.setVisibility(View.GONE);
        detach(serverCard);detach(sourceCard);
        LinearLayout sourceDetails=Ui.col(a);sourceDetails.addView(serverCard,Ui.match());sourceDetails.addView(sourceCard,Ui.match());sourceDetails.setVisibility(View.GONE);
        style.addView(Ui.separator(a));style.addView(notificationLyrics,Ui.match());
        style.addView(Ui.separator(a));
        qualitySummary=Ui.typed(a,Prefs.quality(),Ui.MUTED,OlbyTypography.Role.BODY_SMALL,15);
        style.addView(summaryRow("默认音质",null,qualitySummary,()->toggle(qualityCard)),Ui.match());
        style.addView(qualityCard,Ui.match());
        style.addView(Ui.separator(a));
        style.addView(summaryRow("导入本地音乐与歌词",null,null,()->LocalImport.choose(a)),Ui.match());
        style.addView(Ui.separator(a));
        style.addView(summaryRow("服务器与音源",null,null,()->toggle(sourceDetails)),Ui.match());
        style.addView(sourceDetails,Ui.match());
        style.setLayoutParams(Ui.match());View panel=(View)panes.getParent();if(panel.getLayoutParams() instanceof LinearLayout.LayoutParams){LinearLayout.LayoutParams panelLp=(LinearLayout.LayoutParams)panel.getLayoutParams();panelLp.topMargin=Ui.dp(a,8);panel.setLayoutParams(panelLp);}
        settings.setVisibility(View.GONE);
        library.setLayoutParams(Ui.match());
        panes.setOrientation(LinearLayout.VERTICAL);
        root=scroll;
    }
    private static void detach(View view){if(view.getParent() instanceof ViewGroup)((ViewGroup)view.getParent()).removeView(view);}
    private static void toggle(View view){view.setVisibility(view.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);}
    private LinearLayout summaryRow(String label,String glyph,TextView trailing,Runnable action){
        LinearLayout row=Ui.row(a);row.setGravity(android.view.Gravity.CENTER_VERTICAL);row.setMinimumHeight(Ui.dp(a,Ui.target(a)));
        if(glyph!=null){TextView icon=Ui.icon(a,glyph,null,Ui.MUTED,24);icon.setBackground(null);row.addView(icon,Ui.lp(Ui.dp(a,28),Ui.dp(a,28)));}
        TextView name=Ui.typed(a,label,Ui.TEXT,glyph!=null?OlbyTypography.Role.TITLE_LARGE:OlbyTypography.Role.BODY_LARGE,19);
        if(glyph!=null)name.setPadding(Ui.dp(a,12),0,0,0);name.setMaxLines(2);row.addView(name,Ui.lp(0,-2,1));
        if(trailing!=null)row.addView(trailing);
        TextView arrow=Ui.icon(a,"go",null,Ui.MUTED,18);arrow.setBackground(null);arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(arrow,Ui.lp(Ui.dp(a,24),Ui.dp(a,24)));
        row.setFocusable(true);row.setContentDescription(label);row.setOnClickListener(v->action.run());Ui.glassRow(row);return row;
    }
    private LinearLayout settingsSection(){return Ui.col(a);}
    private void addFieldLabel(LinearLayout parent,String text){
        TextView label=Ui.tv(a,text,13,Ui.TEXT,true);label.setPadding(0,Ui.dp(a,10),0,Ui.dp(a,6));parent.addView(label,Ui.match());
    }

    private void buildQualityChips() {
        qualityBox.removeAllViews();
        LinearLayout pair=null;
        for (int i=0;i<QUALITY_CODES.length;i++) {
            final String code=QUALITY_CODES[i];
            TextView chip=Ui.chip(a,QUALITY_LABELS[i],code.equals(Prefs.quality()));
            if(i%2==0){pair=Ui.row(a);LinearLayout.LayoutParams row=Ui.match();row.topMargin=Ui.dp(a,8);qualityBox.addView(pair,row);}
            LinearLayout.LayoutParams lp=Ui.lp(0,-2,1f);
            {chip.setSingleLine(false);chip.setMaxLines(2);chip.setMinHeight(Ui.dp(a,Ui.target(a)));if(i%2==1)lp.leftMargin=Ui.dp(a,8);}
            chip.setGravity(Gravity.CENTER);
            chip.setOnClickListener(v -> {
                Prefs.put("quality", code);
                styleQualityChips();
                App.toast("默认音质已设为：" + Ui.qualityName(code));
            });
            (pair).addView(chip,lp);
            qualityChips[i]=chip;
        }
    }

    private void styleQualityChips() {
        if(qualitySummary!=null)qualitySummary.setText(Prefs.quality());
        for (int i = 0; i < qualityChips.length; i++) {
            if (qualityChips[i] != null) Ui.tintChip(qualityChips[i], QUALITY_CODES[i].equals(Prefs.quality()));
        }
    }

    @Override
    public void onShow() {
        TextView scheme=library.findViewWithTag("scheme");
        scheme.setText("艺术风格 · "+Aura.NAMES[Aura.choice()]);
        serverEdit.setHint(Prefs.server());
        if (serverEdit.getText().toString().trim().isEmpty()) {
            serverEdit.setText(Prefs.server());
            serverEdit.setSelection(serverEdit.getText().length());
        }
        rebuildAccount();
        refreshLists();
        updateAdminStatus();
        refreshSources();
        styleQualityChips();
        if (!Prefs.loggedIn() && AutoLogin.canAutoLogin()) {
            AutoLogin.ensureAsync(() -> {
                if (a.isFinishing()) return;
                rebuildAccount();
                refreshLists();
                refreshSources();
            });
        }
    }

    public void refreshListsIfStale() {
        rebuildAccount();
        refreshLists();
    }

    // ------------------------------------------------------------ 账号

    private void rebuildAccount() {
        accountCard.removeAllViews();
        accountCard.addView(Ui.sectionTitle(a, "账户与资料库"));
        accountWasLogged = Prefs.loggedIn();
        if (Prefs.loggedIn()) {
            LinearLayout row = Ui.row(a);
            row.setPadding(0, Ui.dp(a, 6), 0, 0);
            TextView avatar = Ui.icon(a, "person", null, Ui.PRIMARY, 22);
            avatar.setGravity(Gravity.CENTER);
            avatar.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(a, 42), Ui.dp(a, 42)));
            avatar.setBackground(Ui.circle(Ui.SURFACE2));
            row.addView(avatar);
            LinearLayout col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            clp.leftMargin = Ui.dp(a, 10);
            col.setLayoutParams(clp);
            col.addView(Ui.tv(a, Prefs.username(), 16, Ui.TEXT, true));
            TextView st = Ui.tv(a, "已登录 · 收藏与歌单自动同步", 12, Ui.PRIMARY, false);
            st.setPadding(0, Ui.dp(a, 2), 0, 0);
            col.addView(st);
            row.addView(col);
            TextView logout = Ui.smallBtn(a, "退出登录", Ui.DANGER);
            row.addView(logout);
            logout.setOnClickListener(v -> confirmLogout());
            accountCard.addView(row);
            return;
        }

        TextView hint = Ui.tv(a, Prefs.serverConfigured() ? "请使用自己的账号登录，密码不会预填或自动使用。" : "请先于服务器设置中配置地址。",12,Ui.MUTED,false);
        hint.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 8));
        accountCard.addView(hint);
        final EditText user = Ui.edit(a, "用户名");
        user.setInputType(InputType.TYPE_CLASS_TEXT);
        user.setText(Prefs.username());
        LinearLayout.LayoutParams ulp = Ui.match();
        accountCard.addView(user, ulp);
        final EditText pass = Ui.edit(a, "密码");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout.LayoutParams plp = Ui.match();
        plp.topMargin = Ui.dp(a, 8);
        accountCard.addView(pass, plp);
        final TextView loginBtn = Ui.button(a, "登录", true);
        LinearLayout.LayoutParams blp = Ui.match();
        blp.topMargin = Ui.dp(a, 10);
        accountCard.addView(loginBtn, blp);
        final TextView loginStatus = Ui.tv(a, "", 12, Ui.DANGER, false);
        loginStatus.setPadding(0, Ui.dp(a, 8), 0, 0);
        accountCard.addView(loginStatus);
        loginBtn.setOnClickListener(v -> {
            if (!Prefs.serverConfigured()) { loginStatus.setText("请先配置服务器地址"); return; }
            final String u = user.getText().toString().trim();
            final String p = pass.getText().toString();
            if (u.isEmpty() || p.isEmpty()) {
                loginStatus.setText("请输入用户名和密码");
                return;
            }
            loginBtn.setEnabled(false);

            loginBtn.setText("登录中…");
            loginStatus.setText("");
            a.hideKeyboard();
            App.bg(() -> {
                try {
                    String token = Api.login(u, p);
                    Prefs.put("username", u);
                    Prefs.put("token", token);
                    Prefs.setManualLogout(false);
                    Prefs.remove("allowDefaultAccountRefresh");
                    JSONObject d;
                    try {
                        d = ListStore.normalize(Api.getLists());
                        ListStore.data = d;
                    } catch (Exception e) {
                        Prefs.logout();
                        throw new Exception("账号验证失败：" + App.errMsg(e));
                    }
                    App.ui(() -> {
                        if (a.isFinishing()) return;
                        rebuildAccount();
                        rebuildLists();
                        refreshSources();
                        App.toast("登录成功：" + u);
                    });
                } catch (Exception e) {
                    final String msg = App.errMsg(e);
                    App.ui(() -> {
                        if (a.isFinishing()) return;
                        loginBtn.setEnabled(true);

                        loginBtn.setText("登录");
                        loginStatus.setText("登录失败：" + msg);
                        App.toast("登录失败：" + msg);
                    });
                }
            });
        });
    }

    private void confirmLogout() {
        MusicDialog.danger(a)
                .setTitle("退出登录")
                .setMessage("退出后将不再同步收藏与歌单，下次启动也不会自动登录；确定退出当前账号？")
                .setPositiveButton("退出", (d, w) -> {
                    Prefs.logout();
                    Prefs.setManualLogout(true);
                    ListStore.data = null;
                    rebuildAccount();
                    refreshLists();
                    refreshSources();
                    App.toast("已退出登录");
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ------------------------------------------------------------ 我的音乐

    private void refreshLists() {
        if (!Prefs.loggedIn()) {
            rebuildLists();
            return;
        }
        if (listsLoading) return;
        listsLoading = true;
        listsErr = null;
        if (ListStore.data == null) rebuildLists();
        ListStore.refresh((ok, msg) -> {
            listsLoading = false;
            if (a.isFinishing()) return;
            if (!ok) listsErr = msg;
            rebuildLists();
        });
    }

    private void rebuildLists() {
        listsCard.removeAllViews();
        listsCard.addView(Ui.sectionTitle(a, "资料库"));
        TextView pickLocal=Ui.button(a,"导入本地音乐与歌词",false);
        pickLocal.setOnClickListener(v -> LocalImport.choose(a));
        listsCard.addView(pickLocal,Ui.match());
        TextView offline=Ui.button(a,"播放已下载与导入歌曲",false);
        Ui.actionGlyph(offline,"download",false);
        offline.setOnClickListener(v -> DownloadedMusic.play(a));
        listsCard.addView(offline,Ui.spacedRow(a));
        if (!Prefs.loggedIn()) {
            TextView hint = Ui.tv(a, "登录后在这里查看播放记录、我的收藏和自建歌单", 12, Ui.MUTED, false);
            hint.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 2));
            listsCard.addView(hint);
            return;
        }
        if (ListStore.data == null) {
            TextView hint = Ui.tv(a, listsLoading ? "正在同步歌单…" : ("同步失败：" + (listsErr == null ? "请稍后重试" : listsErr)), 12, listsLoading ? Ui.MUTED : Ui.DANGER, false);
            hint.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 4));
            listsCard.addView(hint);
            if (!listsLoading) {
                TextView retry = Ui.smallBtn(a, "重试", Ui.PRIMARY);
                listsCard.addView(retry);
                retry.setOnClickListener(v -> refreshLists());
            }
            return;
        }
        JSONObject d = ListStore.normalize(ListStore.data);
        addListRow(d, "default", "播放记录", "queue", false);
        addListRow(d, "love", "我的收藏", "heart", false);
        JSONArray ul = d.optJSONArray("userList");
        if (ul != null) {
            for (int i = 0; i < ul.length(); i++) {
                JSONObject o = ul.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                if (id.isEmpty()) continue;
                addListRow(d, id, o.optString("name", "歌单"), "note", true);
            }
        }
        if (listsErr != null) {
            TextView warn = Ui.tv(a, "同步提示：" + listsErr, 12, Ui.WARN, false);
            warn.setPadding(0, Ui.dp(a, 8), 0, 0);
            listsCard.addView(warn);
        }
        TextView addBtn = Ui.button(a, "＋ 新建歌单", false);
        LinearLayout.LayoutParams alp = Ui.match();
        alp.topMargin = Ui.dp(a, 10);
        listsCard.addView(addBtn, alp);
        addBtn.setOnClickListener(v -> promptNewList());
    }

    private void addListRow(final JSONObject d, final String listId, final String name, String icon, final boolean deletable) {
        LinearLayout row = Ui.row(a);
        row.setPadding(Ui.dp(a, 12), Ui.dp(a, 11), Ui.dp(a, 10), Ui.dp(a, 11));
        row.setMinimumHeight(Ui.dp(a, Ui.target(a)));
        Ui.preparePillRow(row,Ui.SURFACE2);
        LinearLayout.LayoutParams rlp=Ui.match();
        TextView ic = Ui.icon(a, icon, null, Ui.PRIMARY, 20);
        LinearLayout.LayoutParams iconLp = Ui.lp(Ui.dp(a, 22), Ui.dp(a, 24));
        iconLp.rightMargin = Ui.dp(a, 10);
        row.addView(ic, iconLp);
        TextView nm = Ui.tv(a, name, 15, Ui.TEXT, true);
        {nm.setMaxLines(2);nm.setEllipsize(android.text.TextUtils.TruncateAt.END);}
        row.addView(nm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        int count = ListStore.count(d, listId);
        TextView cnt = Ui.tv(a, count + " 首", 12, Ui.MUTED, false);
        cnt.setPadding(Ui.dp(a, 8), 0, 0, 0);
        row.addView(cnt);
        if (deletable) {
            TextView del = Ui.tv(a, " 删除", 12, Ui.DANGER, true);
            del.setPadding(Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4));
            del.setMinimumHeight(Ui.dp(a,Ui.target(a)));del.setMinimumWidth(Ui.dp(a,Ui.target(a)));
            del.setGravity(Gravity.CENTER);
            Ui.styleAction(del,ActionColors.Role.DANGER);
            Motion.press(del);
            del.setOnClickListener(v -> MusicDialog.danger(a)
                    .setTitle("删除歌单")
                    .setMessage("确定删除歌单「" + name + "」吗？此操作会同步到服务器，无法撤销。")
                    .setPositiveButton("删除", (dg, w) -> ListStore.deleteList(listId, (ok, msg) -> {
                        if (ok) {
                            App.toast("歌单已删除");
                            refreshLists();
                        } else {
                            App.toast("删除失败：" + msg);
                        }
                    }))
                    .setNegativeButton("取消", null)
                    .show());
            row.addView(del);
        } else {
            TextView arrow = Ui.tv(a, "  ›", 18, Ui.MUTED, false);
            row.addView(arrow);
        }
        row.setOnClickListener(v -> {
            Intent it = new Intent(a, ListDetailActivity.class);
            it.putExtra("listId", listId);
            it.putExtra("listName", name);
            a.startActivity(it);
        });
        listsCard.addView(Ui.separator(a));
        listsCard.addView(row,rlp);
    }

    private void promptNewList() {
        final EditText et = Ui.edit(a, "输入歌单名称");
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        FrameLayout wrap = new FrameLayout(a);
        int p = Ui.dp(a, 20);
        wrap.setPadding(p, Ui.dp(a, 8), p, 0);
        wrap.addView(et);
        new MusicDialog(a)
                .setTitle("新建歌单")
                .setView(wrap)
                .setPositiveButton("创建", (d, w) -> {
                    final String name = et.getText().toString().trim();
                    if (name.isEmpty()) {
                        App.toast("歌单名称不能为空");
                        return;
                    }
                    ListStore.createList(name, (ok, msg, listId) -> {
                        if (ok) {
                            App.toast("已创建歌单「" + name + "」");
                        } else {
                            App.toast(msg.isEmpty() ? "创建失败" : msg);
                        }
                        refreshLists();
                    });
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ------------------------------------------------------------ 管理员 / 服务器

    private void updateAdminStatus() {
        if (Prefs.adminPass().isEmpty()) {
            adminStatus.setText("未验证管理员：导入/开关/删除音源前请输入后台管理密码");
            adminStatus.setTextColor(Ui.MUTED);
        } else {
            adminStatus.setText("✓ 管理员已验证，可管理自定义音源");
            adminStatus.setTextColor(Ui.PRIMARY);
        }
    }

    private void verifyAdmin(final TextView btn) {
        final String p = adminEdit.getText().toString();
        if (p.isEmpty()) {
            App.toast("请输入管理员密码");
            return;
        }
        btn.setEnabled(false);

        a.hideKeyboard();
        App.bg(() -> {
            final boolean ok = Api.verifyAdmin(p);
            App.ui(() -> {
                btn.setEnabled(true);

                if (ok) {
                    Prefs.put("adminPass", p);
                    adminEdit.setText("");
                    updateAdminStatus();
                    App.toast("管理员验证成功");
                    refreshSources();
                } else {
                    adminStatus.setText("管理员密码错误，请重试（即 TT-Music 后台管理密码）");
                    adminStatus.setTextColor(Ui.DANGER);
                    if (a instanceof MainActivity) {
                        ((MainActivity) a).showError("验证失败", "管理员密码错误，请确认输入的是 TT-Music 后台管理密码。");
                    }
                }
            });
        });
    }

    private String currentScope() {
        return Prefs.loggedIn() ? Prefs.username() : "default";
    }

    // ------------------------------------------------------------ 自定义音源

    private void refreshSources() {
        if (sourcesLoading) return;
        sourcesLoading = true;
        final String scope = currentScope();
        sourcesStatus.setText("正在加载音源列表…");
        App.bg(() -> {
            JSONArray arr = null;
            String err = null;
            try {
                arr = Api.sources(scope);
            } catch (Exception e) {
                err = App.errMsg(e);
            }
            final JSONArray farr = arr;
            final String ferr = err;
            App.ui(() -> {
                sourcesLoading = false;
                if (a.isFinishing()) return;
                renderSources(farr, ferr, scope);
            });
        });
    }

    private void renderSources(JSONArray arr, String err, String scope) {
        sourceBox.removeAllViews();
        String scopeLabel = "default".equals(scope) ? "公开音源" : scope;
        if (err != null) {
            sourcesStatus.setText("音源列表加载失败：" + err);
            sourcesStatus.setTextColor(Ui.DANGER);
            return;
        }
        sourcesStatus.setTextColor(Ui.MUTED);
        int n = arr == null ? 0 : arr.length();
        int enabled = 0;
        if (arr != null) {
            for (int i = 0; i < n; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && o.optBoolean("enabled", false)) enabled++;
            }
        }
        sourcesStatus.setText("账号范围：" + scopeLabel + " · 共 " + n + " 个音源 · 已启用 " + enabled + " 个");
        if (n == 0) {
            TextView empty = Ui.tv(a, "暂无自定义源。\n可点击上方「链接导入」或「上传文件」添加 LX Music 兼容音源。", 12, Ui.MUTED, false);
            empty.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 4));
            OlbyTypography.apply(empty,OlbyTypography.Role.BODY_MEDIUM,17);
            sourceBox.addView(empty);
            return;
        }
        for (int i = 0; i < n; i++) {
            final JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            if(sourceBox.getChildCount()>0) sourceBox.addView(Ui.separator(a));
            sourceBox.addView(buildSourceRow(o,scope));
        }
    }

    private View buildSourceRow(final JSONObject o, final String scope) {
        final String sid = o.optString("id", "");
        final String name = o.optString("name", sid);
        final boolean enabled = o.optBoolean("enabled", false);
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Ui.dp(a, 12), Ui.dp(a, 11), Ui.dp(a, 12), Ui.dp(a, 11));
        card.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        LinearLayout.LayoutParams clp = Ui.spacedRow(a);
        card.setLayoutParams(clp);

        LinearLayout top = Ui.row(a);
        TextView nm = Ui.tv(a, name, 15, Ui.TEXT, true);
        top.addView(nm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView st = Ui.tv(a, enabled ? "● 已启用" : "○ 已禁用", 12, enabled ? Ui.PRIMARY : Ui.MUTED, true);
        top.addView(st);
        card.addView(top);

        StringBuilder meta = new StringBuilder();
        String ver = o.optString("version", "");
        String author = o.optString("author", "");
        if (!ver.isEmpty()) meta.append(ver);
        if (!author.isEmpty()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(author);
        }
        JSONArray sup = o.optJSONArray("supportedSources");
        if (sup != null && sup.length() > 0) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append("支持 ");
            for (int i = 0; i < sup.length(); i++) {
                if (i > 0) meta.append("/");
                meta.append(sup.optString(i, ""));
            }
        }
        if (meta.length() > 0) {
            TextView mt = Ui.tv(a, meta.toString(), 11, Ui.MUTED, false);
            mt.setPadding(0, Ui.dp(a, 4), 0, 0);
            card.addView(mt);
        }
        String desc = o.optString("description", "");
        if (!desc.isEmpty()) {
            TextView dt = Ui.tv(a, desc, 12, Ui.MUTED, false);
            dt.setPadding(0, Ui.dp(a, 4), 0, 0);
            dt.setMaxLines(2);
            dt.setEllipsize(android.text.TextUtils.TruncateAt.END);
            card.addView(dt);
        }
        String status = o.optString("status", "");
        if (!status.isEmpty() && !"success".equals(status)) {
            TextView stt = Ui.tv(a, "状态：" + status, 11, Ui.WARN, false);
            stt.setPadding(0, Ui.dp(a, 4), 0, 0);
            card.addView(stt);
        }

        LinearLayout btns = Ui.row(a);
        LinearLayout.LayoutParams blp = Ui.match();
        blp.topMargin = Ui.dp(a, 9);
        TextView toggle = Ui.smallBtn(a, enabled ? "禁用" : "启用", enabled ? Ui.WARN : Ui.PRIMARY);
        btns.addView(toggle);
        TextView del = Ui.smallBtn(a, "删除", Ui.DANGER);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.leftMargin = Ui.dp(a, 8);
        btns.addView(del, dlp);
        card.addView(btns, blp);

        toggle.setOnClickListener(v -> toggleSource(sid, name, enabled, false));
        del.setOnClickListener(v -> MusicDialog.danger(a)
                .setTitle("删除自定义源")
                .setMessage("确定删除音源「" + name + "」吗？")
                .setPositiveButton("删除", (d, w) -> {
                    if (Prefs.adminPass().isEmpty()) {
                        App.toast("请先验证管理员密码");
                        return;
                    }
                    App.bg(() -> {
                        try {
                            Api.deleteSource(scope, sid);
                            App.ui(() -> {
                                App.toast("已删除音源：" + name);
                                refreshSources();
                            });
                        } catch (Exception e) {
                            final String msg = App.errMsg(e);
                            App.ui(() -> {
                                App.toast("删除失败：" + msg);
                                if (e instanceof Api.ApiException && ((Api.ApiException) e).code == 403) {
                                    Prefs.remove("adminPass");
                                    updateAdminStatus();
                                    refreshSources();
                                }
                            });
                        }
                    });
                })
                .setNegativeButton("取消", null)
                .show());
        return card;
    }

    private void toggleSource(final String sid, final String name, final boolean currentlyEnabled, final boolean allowUnsafe) {
        if (Prefs.adminPass().isEmpty()) {
            App.toast("请先验证管理员密码");
            return;
        }
        final String scope = currentScope();
        App.bg(() -> {
            try {
                JSONObject res = Api.toggleSource(scope, sid, !currentlyEnabled, allowUnsafe);
                if (res.optBoolean("requireUnsafe", false) && !allowUnsafe) {
                    final String msg = res.optString("message", "该脚本需要原生 VM 模式运行，可能存在安全风险，是否继续？");
                    App.ui(() -> MusicDialog.warning(a)
                            .setTitle("安全风险确认")
                            .setMessage(msg)
                            .setPositiveButton("依然启用", (d, w) -> toggleSource(sid, name, currentlyEnabled, true))
                            .setNegativeButton("取消", null)
                            .show());
                    return;
                }
                App.ui(() -> {
                    App.toast((currentlyEnabled ? "已禁用：" : "已启用：") + name);
                    refreshSources();
                });
            } catch (Exception e) {
                final String msg = App.errMsg(e);
                App.ui(() -> {
                    App.toast("操作失败：" + msg);
                    if (e instanceof Api.ApiException && ((Api.ApiException) e).code == 403) {
                        Prefs.remove("adminPass");
                        updateAdminStatus();
                    }
                });
            }
        });
    }

    private void doImportUrl() {
        final String url = importEdit.getText().toString().trim();
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            App.toast("请输入以 http:// 或 https:// 开头的音源脚本地址");
            return;
        }
        if (Prefs.adminPass().isEmpty()) {
            App.toast("请先验证管理员密码");
            return;
        }
        if (importBusy) return;
        importBusy = true;
        importBtn.setEnabled(false);

        importBtn.setText("导入中…");
        a.hideKeyboard();
        final String scope = currentScope();
        App.bg(() -> {
            try {
                JSONObject res = Api.importSource(url, scope, false);
                final JSONObject fres = res;
                App.ui(() -> {
                    importBusy = false;
                    importBtn.setEnabled(true);

                    importBtn.setText("链接导入");
                    handleImportResult(fres, url, scope, false);
                });
            } catch (Exception e) {
                final String msg = App.errMsg(e);
                App.ui(() -> {
                    importBusy = false;
                    importBtn.setEnabled(true);

                    importBtn.setText("链接导入");
                    App.toast("导入失败：" + msg);
                    if (e instanceof Api.ApiException && ((Api.ApiException) e).code == 403) {
                        Prefs.remove("adminPass");
                        updateAdminStatus();
                        refreshSources();
                    }
                });
            }
        });
    }

    private void handleImportResult(JSONObject res, final String url, final String scope, final boolean allowUnsafeRetry) {
        if (res == null) return;
        boolean requireUnsafe = res.optBoolean("requireUnsafe", false);
        boolean success = res.optBoolean("success", false);
        if (requireUnsafe && !allowUnsafeRetry) {
            final String msg = res.optString("message", "该脚本需要原生 VM 模式运行，可能存在安全风险，是否继续导入？");
            MusicDialog.warning(a)
                    .setTitle("安全风险确认")
                    .setMessage(msg)
                    .setPositiveButton("允许并导入", (d, w) -> importForceUnsafe(url, scope))
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        if (!success && res.has("success")) {
            App.toast("导入失败：" + res.optString("error", res.optString("message", "未知错误")));
            return;
        }
        String fn = res.optString("filename", res.optString("id", ""));
        App.toast("导入成功" + (fn.isEmpty() ? "" : "：" + fn));
        importEdit.setText("");
        refreshSources();
    }

    private void importForceUnsafe(final String url, final String scope) {
        App.bg(() -> {
            try {
                JSONObject res = Api.importSource(url, scope, true);
                App.ui(() -> handleImportResult(res, url, scope, true));
            } catch (Exception e) {
                final String msg = App.errMsg(e);
                App.ui(() -> App.toast("导入失败：" + msg));
            }
        });
    }

    private void pickScriptFile() {
        if (Prefs.adminPass().isEmpty()) {
            App.toast("请先验证管理员密码");
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            a.startActivityForResult(i, REQ_PICK_SOURCE);
        } catch (Throwable t) {
            App.toast("无法打开文件选择器：" + App.errMsg(t));
        }
    }

    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQ_PICK_SOURCE || resultCode != android.app.Activity.RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        final String scope = currentScope();
        App.bg(() -> {
            String filename = "source.js";
            String content = null;
            String err = null;
            try {
                Cursor cur = a.getContentResolver().query(uri, null, null, null, null);
                if (cur != null) {
                    try {
                        if (cur.moveToFirst()) {
                            int idx = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                            if (idx >= 0) {
                                String n = cur.getString(idx);
                                if (n != null && !n.isEmpty()) filename = n;
                            }
                        }
                    } finally {
                        cur.close();
                    }
                }
                InputStream in = a.getContentResolver().openInputStream(uri);
                if (in == null) throw new Exception("无法读取文件");
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int len;
                while ((len = in.read(buf)) > 0) {
                    bos.write(buf, 0, len);
                    if (bos.size() > 4 * 1024 * 1024) throw new Exception("脚本文件过大（超过 4MB）");
                }
                in.close();
                content = new String(bos.toByteArray(), StandardCharsets.UTF_8);
                if (content.trim().isEmpty()) throw new Exception("文件内容为空");
            } catch (Exception e) {
                err = App.errMsg(e);
            }
            final String fname = filename;
            final String fcontent = content;
            final String ferr = err;
            App.ui(() -> {
                if (ferr != null) {
                    App.toast("读取文件失败：" + ferr);
                    return;
                }
                uploadScript(fname, fcontent, scope, false);
            });
        });
    }

    private void uploadScript(final String filename, final String content, final String scope, final boolean allowUnsafe) {
        if (uploadBusy) return;
        uploadBusy = true;
        uploadBtn.setEnabled(false);

        uploadBtn.setText("上传中…");
        App.bg(() -> {
            try {
                JSONObject res = Api.uploadSource(filename, content, scope, allowUnsafe);
                if (res.optBoolean("requireUnsafe", false) && !allowUnsafe) {
                    final String msg = res.optString("message", "该脚本需要原生 VM 模式运行，可能存在安全风险，是否继续上传？");
                    App.ui(() -> {
                        uploadBusy = false;
                        uploadBtn.setEnabled(true);

                        uploadBtn.setText("上传文件");
                        MusicDialog.warning(a)
                                .setTitle("安全风险确认")
                                .setMessage(msg)
                                .setPositiveButton("允许并上传", (d, w) -> uploadScript(filename, content, scope, true))
                                .setNegativeButton("取消", null)
                                .show();
                    });
                    return;
                }
                final boolean ok = !res.has("success") || res.optBoolean("success", true);
                final String errMsg = res.optString("error", res.optString("message", "上传失败"));
                App.ui(() -> {
                    uploadBusy = false;
                    uploadBtn.setEnabled(true);

                    uploadBtn.setText("上传脚本文件");
                    if (ok) {
                        App.toast("上传成功：" + res.optString("filename", filename));
                        refreshSources();
                    } else {
                        App.toast("上传失败：" + errMsg);
                    }
                });
            } catch (Exception e) {
                final String msg = App.errMsg(e);
                App.ui(() -> {
                    uploadBusy = false;
                    uploadBtn.setEnabled(true);

                    uploadBtn.setText("上传脚本文件");
                    App.toast("上传失败：" + msg);
                    if (e instanceof Api.ApiException && ((Api.ApiException) e).code == 403) {
                        Prefs.remove("adminPass");
                        updateAdminStatus();
                    }
                });
            }
        });
    }
}
