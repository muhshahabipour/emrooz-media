package com.personal.rozplaytv;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.SparseBooleanArray;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

/** A permission-free pointer confined to this activity's own view hierarchy. */
final class RemoteCursorController {
    interface Listener {
        void changed(boolean enabled);
        void interacted();
    }

    private final ViewGroup root;
    private final Listener listener;
    private final SharedPreferences preferences;
    private final RemoteCursorState state = new RemoteCursorState();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final SparseBooleanArray swallowed = new SparseBooleanArray();
    private final PointerDrawable pointer;
    private RoozPalette palette;
    private ViewGroup surface;
    private Dialog dialog;
    private boolean paused, destroyed, scheduled, centered;
    private long lastFrame, downTime, lastScroll;
    private final View.OnLayoutChangeListener layout = (v,l,t,r,b,ol,ot,or,ob) -> updateBounds();
    private final View.OnAttachStateChangeListener attachment = new View.OnAttachStateChangeListener() {
        @Override public void onViewAttachedToWindow(View v) { updateBounds(); }
        @Override public void onViewDetachedFromWindow(View v) {
            if (!destroyed && v == surface && dialog != null) bindRoot();
        }
    };
    private final Runnable frame = new Runnable() {
        @Override public void run() {
            scheduled = false;
            if (destroyed || paused || !state.enabled()) return;
            if (dialog != null && !dialog.isShowing()) { bindRoot(); return; }
            long now = SystemClock.uptimeMillis();
            RemoteCursorState.Step step = state.step(Math.max(1, Math.min(48, now-lastFrame)));
            lastFrame = now;
            if (step.moved) {
                dispatch(state.pressed() ? MotionEvent.ACTION_MOVE : MotionEvent.ACTION_HOVER_MOVE, 0, 0);
                pointer.invalidateSelf();
                listener.interacted();
            }
            if (!state.pressed() && (step.scrollX != 0 || step.scrollY != 0) && now-lastScroll >= 120) {
                lastScroll = now;
                // Android's vertical wheel axis is positive upward.
                dispatch(MotionEvent.ACTION_SCROLL, step.scrollX, -step.scrollY);
                listener.interacted();
            }
            if (state.moving()) schedule();
        }
    };

    RemoteCursorController(Activity activity, ViewGroup root, Listener listener) {
        this.root = root;
        this.listener = listener;
        palette=RoozPalette.current(activity);
        preferences = activity.getSharedPreferences("rooz-input", Context.MODE_PRIVATE);
        pointer = new PointerDrawable(activity.getResources().getDisplayMetrics().density);
        state.setEnabled(preferences.getBoolean("virtual-cursor-button-choice", true));
        switchSurface(root, null);
    }

    boolean enabled() { return state.enabled(); }
    void refreshAppearance(){palette=RoozPalette.current(root.getContext());pointer.invalidateSelf();}
    void setOverlayVisible(boolean visible){if(state.setOverlayVisible(visible))refreshOverlay();}
    void toggle() {
        boolean value=!enabled();
        preferences.edit().putBoolean("virtual-cursor-button-choice", value).apply();
        setEnabled(value);
    }

    private void setEnabled(boolean enabled) {
        if (destroyed) return;
        boolean changed = state.enabled() != enabled;
        if (!enabled) cancelMotion();
        if (changed) state.setEnabled(enabled);
        if (enabled && changed) { centered = false; updateBounds(); }
        refreshOverlay();
        if (changed) listener.changed(enabled);
    }

    boolean handle(KeyEvent event) {
        if (destroyed) return false;
        int code = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        boolean up = event.getAction() == KeyEvent.ACTION_UP;
        if (!down && !up) return false;
        // Back belongs to navigation; hardware Menu cannot change the input mode.
        if(code==KeyEvent.KEYCODE_BACK||code==KeyEvent.KEYCODE_MENU){if(down)cancelMotion();return false;}
        // Keep consumed pointer gestures ours across dialog/lifecycle changes.
        if (up && swallowed.get(code)) {
            swallowed.delete(code);
            if (!paused && enabled()) releaseKey(code, event.isCanceled());
            return true;
        }
        if (down && swallowed.get(code)) {
            if (event.getRepeatCount() > 0) return true;
            // Some TV firmware drops key-up when another window takes focus.
            // A fresh physical press starts a new gesture; a repeat never does.
            swallowed.delete(code);
        }
        if (paused) return false;
        if (!enabled()) return false;
        int direction = direction(code);
        if (direction != 0) {
            if (down) {
                swallowed.put(code, true);
                state.key(direction, true);
                listener.interacted();
                if (!scheduled) { lastFrame = SystemClock.uptimeMillis()-16; frame.run(); }
            } else state.key(direction, false);
            return true;
        }
        if (isClick(code)) {
            if (down) {
                swallowed.put(code, true);
                if (state.press()) {
                    downTime = SystemClock.uptimeMillis();
                    dispatch(MotionEvent.ACTION_DOWN, 0, 0);
                    pointer.invalidateSelf();
                }
            } else releaseKey(code, event.isCanceled());
            return true;
        }
        return false;
    }

    private void releaseKey(int code, boolean canceled) {
        int direction = direction(code);
        if (direction != 0) {
            state.key(direction, false);
            if (!state.moving()) stopFrames();
        } else if (isClick(code) && state.release()) {
            dispatch(canceled ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP, 0, 0);
            pointer.invalidateSelf();
        }
    }

    private static boolean isClick(int code) {
        return code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER;
    }

    private static int direction(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT: return RemoteCursorState.LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return RemoteCursorState.RIGHT;
            case KeyEvent.KEYCODE_DPAD_UP: return RemoteCursorState.UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return RemoteCursorState.DOWN;
            default: return 0;
        }
    }

    void bindDialog(Dialog target) {
        if (destroyed || target == null || target.getWindow() == null) return;
        View decor = target.getWindow().getDecorView();
        if (!(decor instanceof ViewGroup)) return;
        switchSurface((ViewGroup) decor, target);
        target.setOnKeyListener((d, code, event) -> handle(event));
    }

    void bindRoot() { if (!destroyed) switchSurface(root, null); }

    private void switchSurface(ViewGroup target, Dialog targetDialog) {
        if (surface == target && dialog == targetDialog) { updateBounds(); return; }
        cancelMotion();
        if (surface != null) {
            surface.getOverlay().remove(pointer);
            surface.removeOnLayoutChangeListener(layout);
            surface.removeOnAttachStateChangeListener(attachment);
        }
        if (dialog != null) dialog.setOnKeyListener(null);
        surface = target;
        dialog = targetDialog;
        centered = false;
        surface.addOnLayoutChangeListener(layout);
        surface.addOnAttachStateChangeListener(attachment);
        updateBounds();
        refreshOverlay();
    }

    private void updateBounds() {
        if (destroyed || surface == null) return;
        int width = surface.getWidth(), height = surface.getHeight();
        state.setBounds(width, height);
        pointer.setBounds(0, 0, width, height);
        if (!centered && width > 0 && height > 0) {
            float x = width/2f, y = height/2f;
            View focused = surface.findFocus();
            if (focused != null && focused.getWidth() > 0 && focused.getHeight() > 0) {
                int[] origin = new int[2], focus = new int[2];
                surface.getLocationOnScreen(origin);
                focused.getLocationOnScreen(focus);
                x = focus[0]-origin[0]+focused.getWidth()/2f;
                y = focus[1]-origin[1]+focused.getHeight()/2f;
            }
            state.setPosition(x, y);
            centered = true;
        }
        pointer.invalidateSelf();
    }

    private void refreshOverlay() {
        if (surface == null) return;
        surface.getOverlay().remove(pointer);
        if (!destroyed && !paused && state.visible()) surface.getOverlay().add(pointer);
    }

    private void schedule() {
        if (!scheduled && !destroyed && !paused) {
            scheduled = true;
            handler.postDelayed(frame, 16);
        }
    }

    private void stopFrames() { handler.removeCallbacks(frame); scheduled = false; }

    private void cancelMotion() {
        stopFrames();
        if (state.pressed()) dispatch(MotionEvent.ACTION_CANCEL, 0, 0);
        if (state.enabled()) dispatch(MotionEvent.ACTION_HOVER_EXIT, 0, 0);
        state.cancel();
        pointer.invalidateSelf();
        lastScroll = 0;
    }

    void pause() {
        if (destroyed) return;
        cancelMotion();
        paused = true;
        refreshOverlay();
    }

    void resume() {
        if (destroyed) return;
        paused = false;
        if (dialog != null && !dialog.isShowing()) bindRoot();
        setEnabled(preferences.getBoolean("virtual-cursor-button-choice", true));
        updateBounds();
        refreshOverlay();
    }

    void destroy() {
        if (destroyed) return;
        cancelMotion();
        destroyed = true;
        if (dialog != null) dialog.setOnKeyListener(null);
        if (surface != null) {
            surface.getOverlay().remove(pointer);
            surface.removeOnLayoutChangeListener(layout);
            surface.removeOnAttachStateChangeListener(attachment);
        }
        swallowed.clear();
        dialog = null;
    }

    private void dispatch(int action, float scrollX, float scrollY) {
        if (surface == null || destroyed) return;
        long now = SystemClock.uptimeMillis();
        boolean generic = action == MotionEvent.ACTION_SCROLL || action == MotionEvent.ACTION_HOVER_MOVE || action == MotionEvent.ACTION_HOVER_EXIT;
        MotionEvent.PointerProperties properties = new MotionEvent.PointerProperties();
        properties.id = 0;
        properties.toolType = generic ? MotionEvent.TOOL_TYPE_MOUSE : MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent.PointerCoords coords = new MotionEvent.PointerCoords();
        coords.x = state.x(); coords.y = state.y(); coords.pressure = generic || action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL ? 0 : 1;
        coords.size = 1;
        coords.setAxisValue(MotionEvent.AXIS_HSCROLL, scrollX);
        coords.setAxisValue(MotionEvent.AXIS_VSCROLL, scrollY);
        MotionEvent event = MotionEvent.obtain(generic ? now : downTime, now, action, 1,
                new MotionEvent.PointerProperties[]{properties}, new MotionEvent.PointerCoords[]{coords},
                0, 0, 1, 1, 0, 0, generic ? InputDevice.SOURCE_MOUSE : InputDevice.SOURCE_TOUCHSCREEN, 0);
        try {
            if (dialog != null) {
                if (generic) dialog.dispatchGenericMotionEvent(event); else dialog.dispatchTouchEvent(event);
            } else {
                if (generic) surface.dispatchGenericMotionEvent(event); else surface.dispatchTouchEvent(event);
            }
        } finally { event.recycle(); }
    }

    private final class PointerDrawable extends Drawable {
        private final Drawable arrow,outline;
        PointerDrawable(float density) {
            arrow=loadPointer("player_cursor");
            outline=loadPointer("player_cursor_outline");
            // The Lucide pointer tip is at viewport (4,4); keep it on the click hotspot.
            arrow.setBounds(Math.round(-6*density),Math.round(-6*density),Math.round(30*density),Math.round(30*density));
            outline.setBounds(arrow.getBounds());
        }
        private Drawable loadPointer(String name){
            int id=root.getResources().getIdentifier(name,"drawable",root.getContext().getPackageName());
            return root.getContext().getDrawable(id).mutate();
        }
        @Override public void draw(Canvas canvas) {
            if (paused || !state.visible()) return;
            int save = canvas.save();
            canvas.translate(state.x(), state.y());
            outline.setTint(palette.light?palette.ink:palette.onAccent);
            arrow.setTint(state.pressed()?(palette.light?palette.raised:palette.accent):(palette.light?palette.surface:palette.ink));
            outline.draw(canvas);
            arrow.draw(canvas);
            canvas.restoreToCount(save);
        }
        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter colorFilter) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
