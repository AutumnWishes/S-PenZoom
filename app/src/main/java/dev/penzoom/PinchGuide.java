package dev.penzoom;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Mirrors the latest submitted finger positions, with no interpolation across lifts. */
final class PinchGuide extends View {
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Pinch pinch;
    private final float cx,cy,d;

    PinchGuide(Context context,Pinch pinch,int left,int top,float density){
        super(context);
        this.pinch=pinch;
        cx=pinch.cx-left;
        cy=pinch.cy-top;
        d=density;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    @Override protected void onDraw(Canvas canvas){
        if(!pinch.open())return;
        for(int sign=-1;sign<=1;sign+=2){
            float x=cx+(pinch.vertical?0:sign*pinch.radius);
            float y=cy+(pinch.vertical?sign*pinch.radius:0);
            ink.setColor(0x99301a50);canvas.drawCircle(x,y,11*d,ink);
            ink.setColor(0xffffffff);canvas.drawCircle(x,y,9*d,ink);
            ink.setColor(0xff8542df);canvas.drawCircle(x,y,7*d,ink);
        }
    }
}
