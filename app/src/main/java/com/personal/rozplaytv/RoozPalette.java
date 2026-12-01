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
        background=light?0xfff6f1e7:0xff111316;
        surface=light?0xfffff9f0:0xff1e2023;
        raised=light?0xffede3d6:0xff27282b;
        ink=light?0xff24201d:0xfff6f1e7;
        muted=light?0xff53463c:0xffc6c1b6;
        accent=light?0xff7d4524:0xfff2be76;
        onAccent=light?0xfffff9f0:0xff2e1c0e;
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
