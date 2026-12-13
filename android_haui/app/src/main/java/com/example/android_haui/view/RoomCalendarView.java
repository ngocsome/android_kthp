package com.example.android_haui.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

public final class RoomCalendarView extends View {
    public static final int FREE=0, BOOKED=1, PENDING=2, MAINTENANCE=3;
    private static final int[] COLORS={0xFF149575,0xFFD34C58,0xFFE69921,0xFF64748B};
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Slot> slots=new ArrayList<>();
    private final float density=getResources().getDisplayMetrics().density;

    public static final class Slot {
        public final int from, to, state;
        public Slot(int from, int to, int state) {
            this.from=from;
            this.to=to;
            this.state=state;
        }
    }

    public RoomCalendarView(Context context, AttributeSet attrs) {
        super(context,attrs);
        paint.setTextSize(12*density);
        paint.setTextAlign(Paint.Align.CENTER);
    }

    public void setSlots(List<Slot> data) {
        slots.clear();
        slots.addAll(data);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float left=12*density, width=getWidth()-2*left, row=getHeight()/4f;
        for(int r=0;r<4;r++) {
            int base=r*360;
            float top=r*row+21*density, bottom=top+19*density;
            for(Slot slot:slots) {
                int a=Math.max(base,slot.from), b=Math.min(base+360,slot.to);
                if(a>=b) continue;
                paint.setColor(COLORS[slot.state]);
                canvas.drawRect(left+width*(a-base)/360f,top,
                        left+width*(b-base)/360f,bottom,paint);
            }
            for(int i=0;i<=6;i++) {
                float x=left+width*i/6f;
                paint.setColor(0xFF475569);
                canvas.drawText(Integer.toString(r*6+i),x,top-6*density,paint);
                if(i>0 && i<6) {
                    paint.setColor(0x88FFFFFF);
                    canvas.drawLine(x,top,x,bottom,paint);
                }
            }
        }
    }
}
