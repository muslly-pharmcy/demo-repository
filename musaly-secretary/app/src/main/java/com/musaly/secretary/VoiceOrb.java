package com.musaly.secretary;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import android.os.SystemClock;
import android.animation.ValueAnimator;

/** A touch target plus an animated cue for playback, never a recording indicator. */
final class VoiceOrb extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arc = new RectF(-14, -11, 14, 17);
    private boolean playing;
    private final Shader gradient = new LinearGradient(-32,-36,34,36,
            0xffbafbea,0xff33d9b9, Shader.TileMode.CLAMP);
    VoiceOrb(Context c) {
        super(c);
        setClickable(true);
        setFocusable(true);
        setContentDescription("تحدث إلى المصلي");
        p.setStrokeCap(Paint.Cap.ROUND);
    }
    @Override public CharSequence getAccessibilityClassName() { return "android.widget.Button"; }
    void playing(boolean state) {
        playing = state;
        setContentDescription(state ? "إيقاف الرد الصوتي" : "تحدث إلى المصلي");
        invalidate();
    }
    @Override protected void drawableStateChanged() { super.drawableStateChanged(); invalidate(); }
    @Override protected void onDraw(Canvas c) {
        float s = Math.min(getHeight()/122f, getWidth()/265f);
        c.translate(getWidth()/2f,getHeight()/2f);
        c.scale(s,s);
        boolean move = playing && ValueAnimator.areAnimatorsEnabled();
        double time = move ? SystemClock.uptimeMillis()/120.0 : 0;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        for(int i=0; i<11; i++) {
            p.setColor(i==3 ? 0xffffcb7b : 0xff47cbb9);
            p.setAlpha(235-i*16);
            float h = (float)(3+ Math.pow(Math.sin(time+i*1.94),2)*(19-i));
            int x = 68+i*6;
            c.drawLine(x,-h,x,h,p);
            c.drawLine(-x,-h,-x,h,p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x1954f5d6);
        c.drawCircle(0,0,58,p);
        p.setColor(0x3040eec9);
        c.drawCircle(0,0,49,p);
        p.setShader(gradient);
        c.drawCircle(0,0,isPressed()?36:41,p);
        p.setShader(null);
        p.setColor(0xff073940);
        if (playing) c.drawRoundRect(-12,-12,12,12,4,4,p);
        else {
            c.drawRoundRect(-8,-22,8,9,8,8,p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3.5f);
            c.drawArc(arc,0,180,false,p);
            c.drawLine(0,17,0,23,p);
            c.drawLine(-6,23,6,23,p);
        }
        if(isFocused()) { p.setColor(Color.WHITE); p.setStyle(Paint.Style.STROKE); c.drawCircle(0,0,54,p); }
        if(move) postInvalidateOnAnimation();
    }
}
