package com.unis.assistant;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * LogoAnimationView
 *
 * Creates a temporary animation that "breaks apart" the provided drawable resource into
 * small tiles and animates them outward with scaling/fading. This produces an engaging
 * expansion / breakup effect suitable for a chat assistant splash or reply animation.
 *
 * Usage:
 *   LogoAnimationView v = new LogoAnimationView(context);
 *   v.setLogoResource(R.drawable.app_logo);
 *   root.addView(v, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
 *   v.startAnimationAndAutoRemove();
 */
public class LogoAnimationView extends FrameLayout {

    private int logoResId = -1;
    private int cols = 6;
    private int rows = 6;
    private long baseDuration = 900;
    private final Random rand = new Random();

    public LogoAnimationView(Context ctx){
        super(ctx);
        init();
    }
    public LogoAnimationView(Context ctx, AttributeSet a){ super(ctx,a); init(); }
    public LogoAnimationView(Context ctx, AttributeSet a, int s){ super(ctx,a,s); init(); }

    private void init(){ setClickable(false); setFocusable(false); }

    public void setLogoResource(int resId){ this.logoResId = resId; }

    public void setGrid(int cols, int rows){ this.cols = Math.max(2,cols); this.rows = Math.max(2,rows); }

    public void startAnimationAndAutoRemove(){
        if(logoResId<=0) return;
        final Bitmap bmp = BitmapFactory.decodeResource(getResources(), logoResId);
        if(bmp==null) return;

        // center the logo in the view and create tiles
        int width = bmp.getWidth();
        int height = bmp.getHeight();

        int tileW = Math.max(1, width/cols);
        int tileH = Math.max(1, height/rows);

        List<ImageView> tiles = new ArrayList<>();

        // compute scale to fit the screen center area
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int screenW = dm.widthPixels;
        int screenH = dm.heightPixels;
        float scale = Math.min(screenW*0.6f/width, screenH*0.6f/height);
        scale = Math.max(0.2f, Math.min(1.0f, scale));

        // size of rendered logo
        int renderW = (int)(width * scale);
        int renderH = (int)(height * scale);

        int startX = (screenW - renderW)/2;
        int startY = (screenH - renderH)/2;

        // create tiles
        for(int r=0;r<rows;r++){
            for(int c=0;c<cols;c++){
                int sx = Math.min(width-1, c*tileW);
                int sy = Math.min(height-1, r*tileH);
                int sw = (c==cols-1) ? (width - sx) : tileW;
                int sh = (r==rows-1) ? (height - sy) : tileH;
                try{
                    Bitmap part = Bitmap.createBitmap(bmp, sx, sy, sw, sh);
                    ImageView iv = new ImageView(getContext());
                    iv.setImageBitmap(part);
                    iv.setScaleX(scale);
                    iv.setScaleY(scale);
                    iv.setAlpha(1f);
                    // position within container
                    int x = startX + (int)( ( (float)c * tileW / width) * renderW );
                    int y = startY + (int)( ( (float)r * tileH / height) * renderH );
                    LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.leftMargin = x;
                    lp.topMargin = y;
                    iv.setLayoutParams(lp);
                    this.addView(iv);
                    tiles.add(iv);
                }catch(Exception ignored){ }
            }
        }

        // animate tiles outward with stagger
        List<Animator> anims = new ArrayList<>();
        for(final ImageView iv: tiles){
            // compute random outward vector
            int dirX = rand.nextInt(200) - 100; // -100..100
            int dirY = rand.nextInt(200) - 100;
            float toX = iv.getX() + dirX + (rand.nextInt(100)-50);
            float toY = iv.getY() + dirY + (rand.nextInt(100)-50);

            ObjectAnimator ax = ObjectAnimator.ofFloat(iv, "translationX", 0f, toX - iv.getX());
            ObjectAnimator ay = ObjectAnimator.ofFloat(iv, "translationY", 0f, toY - iv.getY());
            ObjectAnimator aAlpha = ObjectAnimator.ofFloat(iv, "alpha", 1f, 0f);
            ObjectAnimator sxAnim = ObjectAnimator.ofFloat(iv, "scaleX", iv.getScaleX(), iv.getScaleX()*0.4f);
            ObjectAnimator syAnim = ObjectAnimator.ofFloat(iv, "scaleY", iv.getScaleY(), iv.getScaleY()*0.4f);

            AnimatorSet set = new AnimatorSet();
            long dur = baseDuration + rand.nextInt(600);
            set.playTogether(ax, ay, aAlpha, sxAnim, syAnim);
            set.setDuration(dur);
            set.setStartDelay(rand.nextInt(300));
            anims.add(set);
        }

        AnimatorSet all = new AnimatorSet();
        all.playTogether(anims);
        all.addListener(new AnimatorListenerAdapter(){
            @Override public void onAnimationEnd(Animator animation){
                // cleanup on UI thread
                new Handler(Looper.getMainLooper()).post(() -> {
                    try{ ViewGroup parent = (ViewGroup) LogoAnimationView.this.getParent(); if(parent!=null) parent.removeView(LogoAnimationView.this); }
                    catch(Exception ignored){}
                });
            }
        });
        all.start();
    }
}
