package io.github.weizuo909.suixintheatre;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** Passive visual feedback: this view never handles touch or changes navigation. */
final class GestureFeedback extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private String label="";private int dx,dy;private boolean showing;
    private final Runnable dismiss=()->hide();
    GestureFeedback(Context context){super(context);density=getResources().getDisplayMetrics().density;setVisibility(GONE);setClickable(false);setFocusable(false);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    boolean motionEnabled(){return Build.VERSION.SDK_INT>=26?ValueAnimator.areAnimatorsEnabled():Settings.Global.getFloat(getContext().getContentResolver(),Settings.Global.ANIMATOR_DURATION_SCALE,1)>0;}
    void show(String value,int x,int y,boolean transientHint){
        removeCallbacks(dismiss);boolean changed=!showing||!label.equals(value)||dx!=x||dy!=y;label=value;dx=x;dy=y;invalidate();
        if(changed){animate().cancel();showing=true;setVisibility(VISIBLE);setAlpha(motionEnabled()?0:1);setTranslationX(0);setTranslationY(0);animate().alpha(1).translationX(motionEnabled()?dx*10*density:0).translationY(motionEnabled()?dy*10*density:0).setDuration(motionEnabled()?160:0).setInterpolator(new DecelerateInterpolator()).start();}
        if(transientHint)postDelayed(dismiss,650);
    }
    void hide(){removeCallbacks(dismiss);if(!showing)return;showing=false;animate().cancel();animate().alpha(0).translationX(motionEnabled()?dx*14*density:0).translationY(motionEnabled()?dy*14*density:0).setDuration(motionEnabled()?180:0).withEndAction(()->{if(!showing)setVisibility(GONE);}).start();}
    @Override protected void onDetachedFromWindow(){removeCallbacks(dismiss);animate().cancel();super.onDetachedFromWindow();}
    @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);float w=getWidth(),h=getHeight();paint.setStyle(Paint.Style.FILL);paint.setColor(0xee20272c);canvas.drawRoundRect(0,0,w,h,16*density,16*density,paint);
        canvas.save();canvas.translate(w/2,27*density);canvas.rotate(dy<0?-90:dy>0?90:dx<0?180:0);paint.setColor(0xffff922e);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2.5f*density);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);Path arrow=new Path();arrow.moveTo(-11*density,0);arrow.lineTo(10*density,0);arrow.moveTo(2*density,-8*density);arrow.lineTo(10*density,0);arrow.lineTo(2*density,8*density);canvas.drawPath(arrow,paint);canvas.restore();
        paint.setStyle(Paint.Style.FILL);paint.setColor(0xfff6f3ed);paint.setTextSize(14*density);paint.setTextAlign(Paint.Align.CENTER);canvas.drawText(label,w/2,h-16*density,paint);
    }
}
