package com.personal.rozplaytv;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.widget.Button;

final class RoozPalette {
    final boolean light;
    final int background,surface,raised,ink,muted,accent,onAccent,edge,hover,accentPressed;

    private RoozPalette(boolean light){
        this.light=light;
        background=light?0xfff4efe5:0xff090c0f;
        surface=light?0xfffffaf2:0xff13191e;
        raised=light?0xffe8ddce:0xff20272d;
        ink=light?0xff24201d:0xfff7ecd9;
        muted=light?0xff53463c:0xffc6c1b6;
        accent=light?0xff92501f:0xfff5bc63;
        onAccent=light?0xfffff9f0:0xff1d170e;
        edge=light?0xff8a7563:0xff786653;
        hover=light?0xffece0d2:0xff413125;
        accentPressed=light?0xff66361e:0xffdca765;
    }

    static RoozPalette current(Context context){
        return new RoozPalette(context.getSharedPreferences(MainActivity.APPEARANCE_PREFERENCES,Context.MODE_PRIVATE)
            .getBoolean(MainActivity.LIGHT_THEME,false));
    }

    AlertDialog.Builder dialog(Context context){
        String name=light?"RoozLightDialog":"RoozDarkDialog";
        return new AlertDialog.Builder(context,context.getResources().getIdentifier(name,"style",context.getPackageName()));
    }

    void apply(Button button){
        int[][] states={{android.R.attr.state_focused},{android.R.attr.state_hovered},{}};
        button.setBackgroundTintList(new ColorStateList(states,new int[]{accent,hover,raised}));
        button.setTextColor(new ColorStateList(states,new int[]{onAccent,ink,ink}));
    }
}
