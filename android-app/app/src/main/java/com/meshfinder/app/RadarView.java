package com.meshfinder.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/** North-up bearing diagram. Radius deliberately carries no distance scale. */
final class RadarView extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private String label;
    private Integer bearing;

    RadarView(Context context){super(context);}
    void setTarget(String label,Integer bearing){this.label=label;this.bearing=bearing;invalidate();}
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float cx=getWidth()/2f,cy=getHeight()/2f;
        float radius=Math.min(getWidth(),getHeight())*.33f;
        if(radius<30)return;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2);
        paint.setColor(Color.rgb(54,111,116));
        for(int i=1;i<=3;i++)canvas.drawCircle(cx,cy,radius*i/3,paint);
        canvas.drawLine(cx-radius,cy,cx+radius,cy,paint);
        canvas.drawLine(cx,cy-radius,cx,cy+radius,paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(170,243,195));
        paint.setTextSize(18*getResources().getDisplayMetrics().scaledDensity);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("N",cx,cy-radius-15,paint);
        canvas.drawText("S",cx,cy+radius+30,paint);
        canvas.drawText("W",cx-radius-20,cy+6,paint);
        canvas.drawText("E",cx+radius+20,cy+6,paint);
        paint.setColor(Color.WHITE);
        canvas.drawCircle(cx,cy,8,paint);
        paint.setTextSize(12*getResources().getDisplayMetrics().scaledDensity);
        canvas.drawText("Heltec",cx,cy+28,paint);
        if(label!=null && bearing!=null){
            double angle=Math.toRadians(bearing);
            float x=cx+(float)Math.sin(angle)*radius;
            float y=cy-(float)Math.cos(angle)*radius;
            paint.setColor(Color.rgb(255,173,75));
            paint.setStrokeWidth(5);
            canvas.drawLine(cx,cy,x,y,paint);
            canvas.drawCircle(x,y,11,paint);
            paint.setTextSize(13*getResources().getDisplayMetrics().scaledDensity);
            canvas.drawText("Node",x,y<cy?y-18:y+30,paint);
        }
    }
}
