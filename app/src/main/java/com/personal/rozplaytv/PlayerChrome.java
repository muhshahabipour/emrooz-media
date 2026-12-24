package com.personal.rozplaytv;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.HashMap;
import org.json.JSONObject;

/** TV-sized native controls. Geometry scales by physical screen width, not system font density. */
final class PlayerChrome extends LinearLayout {
    interface Actions {void command(String action);void seek(double seconds);void touched();}
    private final RoozPalette palette;
    private final float scale;private final Typeface font;private final Actions actions;
    private final SeekBar timeline;private final TextView elapsed,remaining,state;private final PlayerButton play;
    private final TextView name,subtitle;
    private boolean previousEpisode,nextEpisode;
    private double duration;private boolean dragging;private long lastSeek;
    private final HashMap<String,PlayerButton> buttons=new HashMap<>();
    PlayerChrome(Context context,String title,String label,RoozPalette colors,Actions listener){
        super(context);actions=listener;palette=colors;scale=context.getResources().getDisplayMetrics().widthPixels/1280f;
        font=Typeface.createFromAsset(context.getAssets(),"vazirmatn-medium.ttf");setOrientation(VERTICAL);setPadding(u(30),u(38),u(30),u(14));
        setLayoutDirection(View.LAYOUT_DIRECTION_LTR);setClipChildren(false);setClipToPadding(false);
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{(palette.surface&0xffffff)|0xc0000000,palette.surface}));
        LinearLayout header=row();state=text("در حال اتصال…",12,palette.accent);state.setMaxLines(2);header.addView(state,new LinearLayout.LayoutParams(u(270),-2));
        LinearLayout titles=new LinearLayout(context);titles.setOrientation(VERTICAL);titles.setGravity(Gravity.RIGHT);
        name=text("",30,palette.ink);name.setGravity(Gravity.RIGHT);name.setIncludeFontPadding(false);name.setSingleLine(false);name.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);name.setMaxLines(3);name.setAutoSizeTextTypeUniformWithConfiguration(u(18),u(30),1,TypedValue.COMPLEX_UNIT_PX);titles.addView(name,new LinearLayout.LayoutParams(-1,-2));
        subtitle=text("",16,palette.muted);subtitle.setGravity(Gravity.RIGHT);subtitle.setIncludeFontPadding(false);subtitle.setPadding(0,u(7),0,0);subtitle.setSingleLine(true);subtitle.setEllipsize(TextUtils.TruncateAt.END);titles.addView(subtitle,new LinearLayout.LayoutParams(-1,u(29)));
        setSource(title,label);
        header.addView(titles,new LinearLayout.LayoutParams(0,-2,1));addView(header);
        LinearLayout timeRow=row();timeRow.setPadding(0,u(18),0,u(3));
        elapsed=text("--:--",14,palette.ink);elapsed.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));elapsed.setTextDirection(View.TEXT_DIRECTION_LTR);elapsed.setGravity(Gravity.CENTER);timeRow.addView(elapsed,new LinearLayout.LayoutParams(u(76),u(44)));
        timeline=new SeekBar(context);timeline.setId(View.generateViewId());timeline.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);timeline.setMax(10000);timeline.setProgressTintList(android.content.res.ColorStateList.valueOf(palette.accent));timeline.setThumbTintList(android.content.res.ColorStateList.valueOf(palette.accent));timeline.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(palette.edge));
        timeline.setPadding(u(10),0,u(10),0);timeline.setSplitTrack(false);timeline.setThumbOffset(u(9));
        GradientDrawable track=new GradientDrawable();track.setColor(palette.edge);track.setCornerRadius(u(2));
        GradientDrawable progress=new GradientDrawable();progress.setColor(palette.accent);progress.setCornerRadius(u(2));
        ClipDrawable fill=new ClipDrawable(progress,Gravity.LEFT,ClipDrawable.HORIZONTAL);
        LayerDrawable rail=new LayerDrawable(new Drawable[]{track,fill});rail.setId(0,android.R.id.background);rail.setId(1,android.R.id.progress);
        // Keep the visible rail at 4px while retaining the full 44px hit target.
        // ProgressBar.setMinHeight/setMaxHeight require API 29; layer geometry works on API 23+.
        rail.setLayerHeight(0,u(4));rail.setLayerHeight(1,u(4));
        rail.setLayerGravity(0,Gravity.FILL_HORIZONTAL|Gravity.CENTER_VERTICAL);rail.setLayerGravity(1,Gravity.FILL_HORIZONTAL|Gravity.CENTER_VERTICAL);
        timeline.setProgressDrawable(rail);
        GradientDrawable thumb=new GradientDrawable();thumb.setShape(GradientDrawable.OVAL);thumb.setColor(palette.accent);thumb.setSize(u(19),u(19));timeline.setThumb(thumb);
        timeline.setOnFocusChangeListener((v,focused)->{thumb.setStroke(focused?u(3):0,palette.ink);timeline.invalidate();if(focused)actions.touched();});
        timeline.setOnHoverListener((v,event)->{if(event.getActionMasked()!=MotionEvent.ACTION_HOVER_EXIT)actions.touched();return false;});
        timeline.setContentDescription("موقعیت پخش؛ چپ و راست یا کشیدن نشانگر برای جابه‌جایی");timeRow.addView(timeline,new LinearLayout.LayoutParams(0,u(44),1));
        remaining=text("--:--",14,palette.ink);remaining.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));remaining.setTextDirection(View.TEXT_DIRECTION_LTR);remaining.setGravity(Gravity.CENTER);timeRow.addView(remaining,new LinearLayout.LayoutParams(u(76),u(44)));addView(timeRow);
        timeline.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar s){dragging=true;actions.touched();}
            public void onStopTrackingTouch(SeekBar s){dragging=false;performSeek(s.getProgress());}
            public void onProgressChanged(SeekBar s,int value,boolean user){if(user){actions.touched();if(!dragging)performSeek(value);else elapsed.setText(clock(duration*value/10000d));}}
        });
        LinearLayout footer=row();footer.setPadding(0,0,0,0);footer.setClipChildren(false);
        LinearLayout left=row();addControl(left,"back","بازگشت",false);footer.addView(left,new LinearLayout.LayoutParams(u(310),u(128)));
        LinearLayout transport=row();transport.setGravity(Gravity.CENTER);addControl(transport,"rewind","۱۰ ثانیه عقب",false);
        play=addControl(transport,"play","پخش / مکث",true);addControl(transport,"forward","۱۰ ثانیه جلو",false);footer.addView(transport,new LinearLayout.LayoutParams(0,u(128),1));
        LinearLayout right=row();right.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);addControl(right,"captions","زیرنویس",false);addControl(right,"settings","تنظیمات",false);footer.addView(right,new LinearLayout.LayoutParams(u(310),u(128)));
        addControl(left,"previous_episode","قسمت قبلی",false).setVisibility(GONE);
        addControl(left,"next_episode","قسمت بعدی",false).setVisibility(GONE);
        addView(footer);capabilities(false,null);focusPlay();
    }
    void setSource(String title,String label){
        name.setText(title==null?"":title);
        subtitle.setText(label);
        subtitle.setVisibility(label==null||label.isEmpty()?GONE:VISIBLE);
    }
    void episodes(boolean previous,boolean next){
        previousEpisode=previous;
        nextEpisode=next;
        buttons.get("previous_episode").setVisibility(previous?VISIBLE:GONE);
        buttons.get("next_episode").setVisibility(next?VISIBLE:GONE);
        PlayerButton back=buttons.get("back");
        ViewGroup.LayoutParams size=back.getLayoutParams();
        size.width=u(previous&&next?94:144);
        back.setLayoutParams(size);
        duration=0;dragging=false;lastSeek=0;
        timeline.setProgress(0);
        elapsed.setText("--:--");remaining.setText("--:--");
        play.art.pause=false;play.art.invalidateSelf();
        play.setContentDescription("پخش");
        capabilities(false,null);
    }
    private void performSeek(int progress){if(duration>0&&Double.isFinite(duration)){lastSeek=SystemClock.uptimeMillis();actions.seek(duration*progress/10000d);}}
    void update(double position,double total,String actualState){
        duration=total;if(!dragging)elapsed.setText(clock(position));remaining.setText(clock(total));
        if(!dragging&&SystemClock.uptimeMillis()-lastSeek>1200&&total>0){timeline.setProgress((int)Math.max(0,Math.min(10000,position/total*10000)));timeline.setKeyProgressIncrement(Math.max(1,(int)(10/total*10000)));}
        String label;switch(actualState){case "playing":label="در حال پخش";break;case "paused":label="مکث";break;case "buffering":label="در حال دریافت";break;case "complete":label="پایان پخش";break;default:label="آمادهٔ پخش";}
        state.setText(label);state.setVisibility("playing".equals(actualState)||"paused".equals(actualState)||"complete".equals(actualState)?View.INVISIBLE:View.VISIBLE);Icon art=play.art;art.pause="playing".equals(actualState)||"buffering".equals(actualState);play.setContentDescription(art.pause?"مکث":"پخش");art.invalidateSelf();
    }
    void message(String value){state.setText(value);state.setVisibility(View.VISIBLE);}
    void showRetryPlayback(){
        play.art.pause=false;
        play.art.invalidateSelf();
        play.setContentDescription("تلاش دوباره برای پخش");
    }
    void capabilities(boolean ready,JSONObject caps){
        View previousFocus=findFocus();
        for(String action:buttons.keySet()){
            String capability=action.equals("rewind")||action.equals("forward")?"seek":action;
            boolean enabled=action.equals("back")||action.equals("settings")
                ||action.equals("previous_episode")&&previousEpisode||action.equals("next_episode")&&nextEpisode
                ||ready&&caps!=null&&caps.optBoolean(capability,false);
            PlayerButton button=buttons.get(action);button.setEnabled(enabled);button.setFocusable(enabled);button.setAlpha(enabled?1f:.35f);button.setPointerIcon(PointerIcon.getSystemIcon(getContext(),enabled?PointerIcon.TYPE_HAND:PointerIcon.TYPE_ARROW));
        }
        boolean seek=ready&&caps!=null&&caps.optBoolean("seek",false);timeline.setEnabled(seek);timeline.setFocusable(seek);timeline.setAlpha(seek?1f:.35f);
        wireFocus(seek);
        if(previousFocus!=null&&!previousFocus.isEnabled()&&hasWindowFocus()&&getVisibility()==View.VISIBLE)focusPlay();
    }
    boolean isBackFocused(){return buttons.get("back").hasFocus();}
    void focusPlay(){(play.isEnabled()?play:buttons.get("back")).requestFocus();}
    int u(float value){return Math.max(value>0?1:0,Math.round(value*scale));}
    private LinearLayout row(){LinearLayout row=new LinearLayout(getContext());row.setGravity(Gravity.CENTER_VERTICAL);row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);return row;}
    TextView text(String value,int size,int color){TextView t=new TextView(getContext());t.setText(value);t.setTypeface(font);t.setTextColor(color);t.setTextSize(TypedValue.COMPLEX_UNIT_PX,u(size));return t;}
    void invoke(String action){actions.command(action);}
    private void wireFocus(boolean seek){
        java.util.ArrayList<PlayerButton> enabled=new java.util.ArrayList<>();
        for(String action:new String[]{"back","previous_episode","next_episode","rewind","play","forward","captions","settings"}){PlayerButton button=buttons.get(action);if(button!=null&&button.isEnabled())enabled.add(button);}
        for(int i=0;i<enabled.size();i++){
            PlayerButton button=enabled.get(i);button.setNextFocusLeftId(enabled.get(Math.max(0,i-1)).getId());button.setNextFocusRightId(enabled.get(Math.min(enabled.size()-1,i+1)).getId());
            button.setNextFocusUpId(seek?timeline.getId():button.getId());button.setNextFocusDownId(button.getId());button.setNextFocusForwardId(enabled.get(Math.min(enabled.size()-1,i+1)).getId());
        }
        if(!enabled.isEmpty()){timeline.setNextFocusDownId(play.isEnabled()?play.getId():enabled.get(0).getId());timeline.setNextFocusUpId(timeline.getId());timeline.setNextFocusLeftId(timeline.getId());timeline.setNextFocusRightId(timeline.getId());}
    }
    private PlayerButton addControl(LinearLayout row,String action,String label,boolean primary){
        boolean transport=primary||action.equals("rewind")||action.equals("forward");
        PlayerButton button=new PlayerButton(getContext(),action,label,transport,primary);button.setId(View.generateViewId());button.setFocusable(true);button.setClickable(true);button.setContentDescription(label);button.setTooltipText(label);
        button.setPointerIcon(PointerIcon.getSystemIcon(getContext(),PointerIcon.TYPE_HAND));
        button.setBackground(new ControlBackground(primary,transport));
        button.setOnFocusChangeListener((v,focused)->{if(focused)actions.touched();});
        button.setOnHoverListener((v,event)->{if(event.getActionMasked()!=MotionEvent.ACTION_HOVER_EXIT)actions.touched();return false;});
        button.setOnClickListener(v->{actions.touched();actions.command(action);});
        int width=action.endsWith("_episode")?106:action.equals("back")?144:150;
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(u(primary?124:transport?82:width),u(primary?124:transport?82:52));lp.setMargins(transport?u(12):0,0,transport?u(12):action.equals("captions")?u(6):0,0);row.addView(button,lp);buttons.put(action,button);return button;
    }
    /** Standard Android widgets own content rendering; the parent owns focus and clicks. */
    private final class PlayerButton extends FrameLayout {
        final Icon art;
        PlayerButton(Context context,String action,String label,boolean transport,boolean primary){
            super(context);setLayoutDirection(View.LAYOUT_DIRECTION_LTR);setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            int layout=context.getResources().getIdentifier("player_button","layout",context.getPackageName());
            LayoutInflater.from(context).inflate(layout,this,true);
            ImageView image=(ImageView)findViewById(context.getResources().getIdentifier("player_button_icon","id",context.getPackageName()));
            TextView caption=(TextView)findViewById(context.getResources().getIdentifier("player_button_label","id",context.getPackageName()));
            int size=u(primary?44:transport?39:action.endsWith("_episode")?20:29);
            image.setLayoutParams(new LinearLayout.LayoutParams(size,size));
            art=new Icon(context,action,primary?palette.onAccent:palette.ink);image.setImageDrawable(art);
            caption.setTypeface(font);caption.setTextSize(TypedValue.COMPLEX_UNIT_PX,u(action.endsWith("_episode")?13:16));caption.setTextColor(palette.ink);caption.setText(label);
            LinearLayout.LayoutParams params=(LinearLayout.LayoutParams)caption.getLayoutParams();params.leftMargin=u(9);caption.setLayoutParams(params);
            caption.setVisibility(transport?View.GONE:View.VISIBLE);
        }
    }
    /** A separate ring keeps the primary action visually centered and makes TV focus unambiguous. */
    private final class ControlBackground extends Drawable {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private final boolean primary,circle;private boolean focused,hovered,pressed;
        ControlBackground(boolean prominent,boolean round){primary=prominent;circle=round;}
        @Override public boolean isStateful(){return true;}
        @Override protected boolean onStateChange(int[] states){boolean f=false,h=false,p=false;for(int value:states){f|=value==android.R.attr.state_focused;h|=value==android.R.attr.state_hovered;p|=value==android.R.attr.state_pressed;}focused=f;hovered=h;pressed=p;invalidateSelf();return true;}
        @Override public void draw(Canvas canvas){
            RectF bounds=new RectF(getBounds());float inset=primary?u(10):circle?0:scale*.5f;bounds.inset(inset,inset);float radius=circle?bounds.height()/2:u(27);
            paint.setStyle(Paint.Style.FILL);paint.setColor(primary?(pressed?palette.accentPressed:palette.accent):pressed||hovered||focused?palette.hover:palette.raised);canvas.drawRoundRect(bounds,radius,radius,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(scale);paint.setColor(hovered||focused?palette.accent:palette.edge);
            if(!circle)canvas.drawRoundRect(bounds,radius,radius,paint);
            // Draw the primary ring separately from the focus indicator.
            if(primary){RectF ring=new RectF(getBounds());ring.inset(scale*1.5f,scale*1.5f);paint.setColor(palette.accent);paint.setStrokeWidth(u(3));canvas.drawRoundRect(ring,ring.height()/2,ring.height()/2,paint);}
            if(focused){RectF ring=new RectF(getBounds());ring.inset(u(primary?5:2),u(primary?5:2));paint.setColor(primary?palette.ink:palette.accent);paint.setStrokeWidth(u(2));canvas.drawRoundRect(ring,circle?ring.height()/2:u(28),circle?ring.height()/2:u(28),paint);}
            paint.setStyle(Paint.Style.FILL);
        }
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);}@Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);}@Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    static String clock(double value){if(!Double.isFinite(value)||value<0)return "--:--";int n=(int)value;return n>=3600?String.format(java.util.Locale.ROOT,"%d:%02d:%02d",n/3600,n/60%60,n%60):String.format(java.util.Locale.ROOT,"%d:%02d",n/60,n%60);}
    /** Uses the same Lucide vector geometry as the approved preview. */
    private static final class Icon extends Drawable {
        final String kind;private final Drawable normal,paused;boolean pause;private final Paint number=new Paint(Paint.ANTI_ALIAS_FLAG);
        Icon(Context context,String name,int color){
            kind=name;normal=load(context,name,color);paused=name.equals("play")?load(context,"pause",color):normal;
            number.setColor(color);number.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));number.setTextAlign(Paint.Align.CENTER);
        }
        private static Drawable load(Context context,String name,int color){
            int id=context.getResources().getIdentifier("player_"+name,"drawable",context.getPackageName());
            if(id==0)throw new IllegalArgumentException("Missing approved player icon: "+name);
            Drawable drawable=context.getDrawable(id).mutate();drawable.setTint(color);return drawable;
        }
        @Override public void draw(Canvas canvas){
            Drawable vector=kind.equals("play")&&pause?paused:normal;vector.setBounds(getBounds());vector.draw(canvas);
            if(kind.equals("rewind")||kind.equals("forward")){
                number.setTextSize(getBounds().width()*12f/39f);
                float y=getBounds().exactCenterY()+getBounds().width()*2f/39f-(number.ascent()+number.descent())/2f;
                canvas.drawText("10",getBounds().exactCenterX(),y,number);
            }
        }
        @Override public void setAlpha(int alpha){normal.setAlpha(alpha);if(paused!=normal)paused.setAlpha(alpha);number.setAlpha(alpha);}
        @Override public void setColorFilter(ColorFilter filter){normal.setColorFilter(filter);if(paused!=normal)paused.setColorFilter(filter);number.setColorFilter(filter);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
