package com.ttmusic.app;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.view.View;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.view.ViewGroup;

/** Keep native focus, scrolling and accessibility for choices on both touchscreens. */
final class MusicDialog extends AlertDialog.Builder {
    private final ActionColors.Role positiveRole;
    MusicDialog(Context context) { this(context,ActionColors.Role.PRIMARY); }
    private MusicDialog(Context context,ActionColors.Role role) {super(new android.view.ContextThemeWrapper(context,SystemSkin.light()?android.R.style.Theme_Material_Light_Dialog_Alert:android.R.style.Theme_Material_Dialog_Alert));positiveRole=role;}
    static MusicDialog danger(Context c) {return new MusicDialog(c,ActionColors.Role.DANGER);}
    static MusicDialog warning(Context c) {return new MusicDialog(c,ActionColors.Role.WARNING);}
    static MusicDialog neutral(Context c) {return new MusicDialog(c,ActionColors.Role.TERTIARY);}

    @Override public AlertDialog create() {
        AlertDialog dialog=super.create();
        dialog.setOnShowListener(ignored->{
            Context context=dialog.getContext();
            if(dialog.getWindow()!=null) Ui.dialog(dialog.getWindow());
            // Only explicit framework title/message IDs; custom editor fields keep their own roles.
            View msg=dialog.findViewById(android.R.id.message);
            if(msg instanceof android.widget.TextView)OlbyTypography.apply((android.widget.TextView)msg,OlbyTypography.Role.BODY_MEDIUM,18);
            int titleId=context.getResources().getIdentifier("alertTitle","id","android");
            View title=titleId==0?null:dialog.findViewById(titleId);
            if(title instanceof android.widget.TextView)OlbyTypography.apply((android.widget.TextView)title,OlbyTypography.Role.TITLE_LARGE,24);
            if(dialog.getListView()!=null) {
                // Native option lists keep Android scrolling/click callbacks but use a rounded selector rather than the old gray rectangle.
                dialog.getListView().setSelector(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
                {dialog.getListView().setBackgroundColor(android.graphics.Color.TRANSPARENT);dialog.getListView().setClipToOutline(false);dialog.getListView().setClipToPadding(false);dialog.getListView().setPadding(Ui.dp(context,16),Ui.dp(context,8),Ui.dp(context,16),Ui.dp(context,8));}
                dialog.getListView().setDivider(null);
                dialog.getListView().setCacheColorHint(android.graphics.Color.TRANSPARENT);
            }
            for(int id:new int[]{AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL,AlertDialog.BUTTON_POSITIVE}) {
                Button action=dialog.getButton(id);
                if(action==null) continue;
                Ui.dialogAction(action,id==AlertDialog.BUTTON_POSITIVE?positiveRole:ActionColors.Role.TERTIARY);
            }
        });
        return dialog;
    }

    @Override public MusicDialog setItems(CharSequence[] items,android.content.DialogInterface.OnClickListener listener) {
        
        Context context=getContext();
        android.widget.ArrayAdapter<CharSequence> adapter=new android.widget.ArrayAdapter<CharSequence>(
                context,android.R.layout.simple_list_item_1,items) {
            @Override public View getView(int pos,View recycled,ViewGroup parent) {
                android.widget.TextView t=(android.widget.TextView)super.getView(pos,recycled,parent);
                if(recycled==null){
                    OlbyTypography.apply(t,OlbyTypography.Role.BODY_LARGE,20);
                    t.setTextColor(Ui.TEXT);
                    t.setMinHeight(Ui.dp(context,Ui.target(context)));
                    {
                        t.setGravity(android.view.Gravity.CENTER_VERTICAL);
                        t.setPaddingRelative(Ui.dp(context,16),Ui.dp(context,8),Ui.dp(context,16),Ui.dp(context,8));
                        t.setMaxLines(Integer.MAX_VALUE);
                        Ui.glassRow(t);
                    }
                }
                return t;
            }
        };
        super.setAdapter(adapter,listener);
        return this;
    }
    @Override public MusicDialog setSingleChoiceItems(CharSequence[] items,int selected,
            android.content.DialogInterface.OnClickListener listener) {
        Context context=getContext();
        ColorStateList colors=new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},
                new int[]{Ui.TEXT,Ui.TEXT});
        android.widget.ArrayAdapter<CharSequence> adapter=new android.widget.ArrayAdapter<CharSequence>(
                context,android.R.layout.simple_list_item_single_choice,items) {
            @Override public View getView(int pos,View recycled,ViewGroup parent) {
                CheckedTextView t=(CheckedTextView)super.getView(pos,recycled,parent);
                if(recycled==null) {
                    t.setCheckMarkDrawable(null);
                    android.graphics.drawable.StateListDrawable check=new android.graphics.drawable.StateListDrawable();
                    check.addState(new int[]{android.R.attr.state_checked},new UiIcon("check",Ui.TEXT,Ui.dp(context,22)));
                    check.addState(new int[]{},new UiIcon("check",0,Ui.dp(context,22)));
                    t.setCompoundDrawablesRelativeWithIntrinsicBounds(null,null,check,null);
                    t.setTextColor(colors);
                    OlbyTypography.apply(t,OlbyTypography.Role.BODY_LARGE,20);
                    
                    t.setMinHeight(Ui.dp(context,Ui.target(context)));
                    int side=Ui.dp(context,24);
                    t.setPaddingRelative(side,0,side,0);
                }
                boolean active=pos==selected;
                {Ui.glassRow(t);t.setSelected(active);}
                t.setTextColor(Ui.TEXT);
                OlbyTypography.apply(t,active?OlbyTypography.Role.TITLE_MEDIUM:OlbyTypography.Role.BODY_LARGE,20);
                t.setChecked(active);
                return t;
            }
        };
        super.setSingleChoiceItems(adapter,selected,listener);
        return this;
    }
}


