package com.personal.rozplaytv;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

/** Native, D-pad friendly presentation for the optional and required update flows. */
final class UpdatePrompt {
    private final MainActivity activity;
    private final RoozPalette palette;
    private final AlertDialog dialog;
    private final TextView statusTitle;
    private final TextView statusDetails;
    private final ProgressBar progress;
    private final Button primary;
    private final Button secondary;

    UpdatePrompt(MainActivity activity,String version,boolean required){
        this.activity=activity;
        palette=RoozPalette.current(activity);
        LinearLayout panel=new LinearLayout(activity);
        panel.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(24),dp(22),dp(24),dp(22));
        panel.setBackground(surface(palette.surface,22,palette.edge));

        LinearLayout header=new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo=new ImageView(activity);
        logo.setImageDrawable(activity.getApplicationInfo().loadIcon(activity.getPackageManager()));
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        header.addView(logo,new LinearLayout.LayoutParams(dp(48),dp(48)));

        TextView heading=text(required?"به‌روزرسانی لازم است":"نسخهٔ جدید آماده است",24,palette.ink,true);
        LinearLayout.LayoutParams headingParams=new LinearLayout.LayoutParams(0,-2,1);
        headingParams.setMarginStart(dp(14));
        headingParams.setMarginEnd(dp(10));
        header.addView(heading,headingParams);

        TextView versionLabel=text("v"+version,18,palette.accent,true);
        versionLabel.setTextDirection(View.TEXT_DIRECTION_LTR);
        versionLabel.setGravity(Gravity.CENTER);
        versionLabel.setBackground(surface(palette.raised,12,Color.TRANSPARENT));
        versionLabel.setPadding(dp(12),dp(7),dp(12),dp(7));
        header.addView(versionLabel,new LinearLayout.LayoutParams(-2,-2));
        panel.addView(header,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout status=new LinearLayout(activity);
        status.setOrientation(LinearLayout.VERTICAL);
        status.setPadding(dp(16),dp(13),dp(16),dp(14));
        status.setBackground(surface(palette.raised,14,Color.TRANSPARENT));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        statusTitle=text("",17,palette.ink,true);
        statusDetails=text("",16,palette.muted,false);
        statusDetails.setLineSpacing(dp(2),1.12f);
        status.addView(statusTitle,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout.LayoutParams detailParams=new LinearLayout.LayoutParams(-1,-2);
        detailParams.topMargin=dp(3);
        status.addView(statusDetails,detailParams);

        progress=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setIndeterminateTintList(ColorStateList.valueOf(palette.accent));
        progress.setContentDescription("در حال دریافت نسخه");
        progress.setVisibility(View.GONE);
        LinearLayout.LayoutParams progressParams=new LinearLayout.LayoutParams(-1,dp(6));
        progressParams.topMargin=dp(12);
        status.addView(progress,progressParams);
        LinearLayout.LayoutParams statusParams=new LinearLayout.LayoutParams(-1,-2);
        statusParams.topMargin=dp(18);
        panel.addView(status,statusParams);

        LinearLayout actions=new LinearLayout(activity);
        primary=action("به‌روزرسانی",true);
        secondary=action(required?"خروج":"بعداً",false);
        primary.setNextFocusLeftId(secondary.getId());
        secondary.setNextFocusRightId(primary.getId());
        LinearLayout.LayoutParams primaryParams=new LinearLayout.LayoutParams(0,-2,1);
        primaryParams.setMarginEnd(dp(10));
        actions.addView(primary,primaryParams);
        actions.addView(secondary,new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams actionsParams=new LinearLayout.LayoutParams(-1,-2);
        actionsParams.topMargin=dp(16);
        panel.addView(actions,actionsParams);

        ScrollView scroll=new ScrollView(activity);
        scroll.setFocusable(false);
        scroll.addView(panel,new ScrollView.LayoutParams(-1,-2));
        dialog=palette.dialog(activity).setView(scroll).setCancelable(!required).create();
        dialog.setCanceledOnTouchOutside(false);
    }

    void show(Runnable update,Runnable alternate,Runnable cancel){
        primary.setOnClickListener(v->update.run());
        secondary.setOnClickListener(v->{alternate.run();dialog.dismiss();});
        if(cancel!=null)dialog.setOnCancelListener(d->cancel.run());
        Window window=dialog.getWindow();
        RoozApplication.secure(window);
        dialog.show();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setDimAmount(.62f);
        int available=activity.getResources().getDisplayMetrics().widthPixels-dp(40);
        window.setLayout(Math.min(dp(600),available),-2);
        primary.requestFocus();
    }

    void setState(String title,String details,boolean busy,String action){
        statusTitle.setText(title);
        statusDetails.setText(details);
        progress.setVisibility(busy?View.VISIBLE:View.GONE);
        primary.setText(action);
        primary.setEnabled(!busy);
        if(!busy&&dialog.isShowing())primary.requestFocus();
    }

    void onDismiss(Runnable listener){dialog.setOnDismissListener(d->listener.run());}
    boolean isShowing(){return dialog.isShowing();}
    void dismiss(){dialog.dismiss();}

    private TextView text(String value,int size,int color,boolean bold){
        TextView text=new TextView(activity);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        if(bold)text.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return text;
    }

    private Button action(String name,boolean main){
        Button button=new Button(activity);
        button.setId(View.generateViewId());
        button.setText(name);
        button.setTextSize(17);
        button.setAllCaps(false);
        button.setMinHeight(dp(52));
        button.setPadding(dp(12),dp(6),dp(12),dp(6));
        button.setFocusable(true);
        button.setBackgroundTintList(null);
        int[] disabled={-android.R.attr.state_enabled};
        int[] focused={android.R.attr.state_focused};
        StateListDrawable background=new StateListDrawable();
        background.addState(disabled,surface(palette.raised,12,Color.TRANSPARENT));
        background.addState(focused,surface(main?palette.accent:palette.hover,12,palette.ink));
        background.addState(new int[0],surface(main?palette.accent:palette.raised,12,Color.TRANSPARENT));
        button.setBackground(background);
        int foreground=main?palette.onAccent:palette.ink;
        button.setTextColor(new ColorStateList(new int[][]{disabled,new int[0]},
            new int[]{palette.muted,foreground}));
        return button;
    }

    private GradientDrawable surface(int fill,int radius,int stroke){
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        if(stroke!=Color.TRANSPARENT)shape.setStroke(dp(1),stroke);
        return shape;
    }

    private int dp(int value){
        return Math.round(value*activity.getResources().getDisplayMetrics().density);
    }
}
