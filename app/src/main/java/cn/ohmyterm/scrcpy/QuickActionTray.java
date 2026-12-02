package cn.ohmyterm.scrcpy;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.EnumMap;
import java.util.Map;

/** Local tray state and drag rendering stay independent of video and remote input. */
final class QuickActionTray extends FrameLayout {
    enum Action { BACK, HOME, RECENTS, LEFT, RIGHT, ZOOM_OUT, ZOOM_IN, FIT, ACTUAL, NOTIFICATIONS, SETTINGS, TEXT, PIP, SCREEN_OFF, SCREEN_ON, POWER, DISCONNECT }
    interface Listener { void action(Action action); }
    private static final String PREFIX="controls.tray.";
    private static final int BASE_WIDTH_DP=176;
    private static final float MIN_SCALE=.65f,MAX_SCALE=2f;
    static final int HANDLE_VISIBLE_DP=18,HANDLE_TOUCH_DP=28;
    private static final int PANEL_GAP_DP=6;
    private static final int OUTLINE=0xff839fae,ACCENT=0xff7de5c5,ACCENT_INK=0xff092e30;
    private final SharedPreferences prefs;
    private final Listener listener;
    private final boolean viewOnly;
    private final LinearLayout dock, panel, moreActions;
    private final FrameLayout panelFrame;
    private final ScrollView scroll;
    private final View resizeGrip;
    private final TextView title, percent;
    private final ImageButton handle, pin, moreButton;
    private final Map<Action,View> buttons=new EnumMap<>(Action.class);
    private boolean open,pinned,more,dragging,resizing,resizeFinishing,leftEdge,draggingHandle,openingFromHandle,legacyEdge;
    private float handleY;
    private float trayScale,renderScale=1f,resizeScale,resizeX,resizeY,resizeWidth,resizeHeight;
    private float anchorX,anchorY,startX,startY,downX,downY;
    private final int slop;
    private int contentLimit;

    QuickActionTray(Context context,SharedPreferences prefs,boolean viewOnly,Listener listener) {
        super(context);this.prefs=prefs;this.viewOnly=viewOnly;this.listener=listener;
        setId(R.id.quick_tray);setClipChildren(false);
        open=prefs.getBoolean(PREFIX+"open",false);pinned=prefs.getBoolean(PREFIX+"pinned",false);more=prefs.getBoolean(PREFIX+"more",false);
        anchorX=prefs.getFloat(PREFIX+"anchorX",1f);anchorY=prefs.getFloat(PREFIX+"anchorY",-1f);
        leftEdge=prefs.getBoolean(PREFIX+"left",false);handleY=prefs.getFloat(PREFIX+"handleY",anchorY);legacyEdge=!prefs.contains(PREFIX+"handleY");
        // Convert the previous width preference into the equivalent uniform scale.
        trayScale=Math.max(MIN_SCALE,Math.min(MAX_SCALE,prefs.getFloat(PREFIX+"scale",prefs.getFloat(PREFIX+"widthDp",BASE_WIDTH_DP)/BASE_WIDTH_DP)));
        slop=ViewConfiguration.get(context).getScaledTouchSlop();
        dock=row();dock.setGravity(Gravity.TOP);addView(dock,new LayoutParams(-2,-2));
        panel=column();panel.setPadding(dp(8),dp(6),dp(8),dp(8));panel.setBackground(background(0xff102633,16));
        LinearLayout.LayoutParams panelParams=new LinearLayout.LayoutParams(-2,-2);
        panelFrame=new FrameLayout(context){
            @Override protected void onMeasure(int widthSpec,int heightSpec){
                // Measure once in logical coordinates, then scale the entire panel, including icons and touch mapping.
                panel.measure(MeasureSpec.makeMeasureSpec(dp(BASE_WIDTH_DP),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(contentLimit+dp(46),MeasureSpec.AT_MOST));
                int width=Math.round(panel.getMeasuredWidth()*renderScale),height=Math.round(panel.getMeasuredHeight()*renderScale);
                for(int i=1;i<getChildCount();i++)getChildAt(i).measure(MeasureSpec.makeMeasureSpec(dp(28),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(dp(28),MeasureSpec.EXACTLY));
                setMeasuredDimension(width,height);
            }
        };
        panelFrame.setId(R.id.tray_panel);dock.addView(panelFrame,panelParams);
        panel.setPivotX(0);panel.setPivotY(0);panelFrame.addView(panel,new FrameLayout.LayoutParams(dp(BASE_WIDTH_DP),-2,Gravity.TOP|Gravity.LEFT));
        LinearLayout header=row();header.setGravity(Gravity.CENTER_VERTICAL);
        title=new TextView(context);title.setId(R.id.tray_drag);title.setTextColor(0xffc3d7e2);title.setTextSize(12);title.setGravity(Gravity.CENTER_VERTICAL);
        title.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_tray_drag,0,0,0);title.setCompoundDrawablePadding(dp(6));
        header.addView(title,new LinearLayout.LayoutParams(dp(32),dp(32)));title.setOnTouchListener(this::drag);
        percent=new TextView(context);percent.setTextColor(0xffc3d7e2);percent.setTextSize(12);percent.setGravity(Gravity.CENTER);percent.setText("100%");percent.setId(R.id.tray_zoom_percent);
        percent.setOnTouchListener(this::drag);header.addView(percent,new LinearLayout.LayoutParams(0,dp(32),1));
        pin=iconButton(R.drawable.ic_tray_pin);pin.setId(R.id.tray_pin);pin.setPadding(dp(8),dp(8),dp(8),dp(8));header.addView(pin,new LinearLayout.LayoutParams(dp(36),dp(32)));
        pin.setOnClickListener(v->{pinned=!pinned;prefs.edit().putBoolean(PREFIX+"pinned",pinned).apply();render();});panel.addView(header);
        scroll=new ScrollView(context){@Override protected void onMeasure(int w,int h){super.onMeasure(w,MeasureSpec.getMode(h)==MeasureSpec.EXACTLY?h:MeasureSpec.makeMeasureSpec(contentLimit,MeasureSpec.AT_MOST));}};
        scroll.setId(R.id.tray_scroll);scroll.setFillViewport(false);panel.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout actions=column();scroll.addView(actions);
        addRow(actions,action(Action.BACK,true),action(Action.HOME,true),action(Action.RECENTS,true));
        addRow(actions,action(Action.LEFT,true),action(Action.FIT,true),action(Action.RIGHT,true));
        addRow(actions,action(Action.ZOOM_OUT,true),action(Action.ACTUAL,false),action(Action.ZOOM_IN,true));
        moreActions=column();actions.addView(moreActions,new LinearLayout.LayoutParams(-1,-2));
        addRow(moreActions,action(Action.NOTIFICATIONS,true),action(Action.SETTINGS,true),action(Action.TEXT,true));
        addRow(moreActions,action(Action.SCREEN_OFF,true),action(Action.SCREEN_ON,true),action(Action.POWER,true));
        moreButton=iconButton(R.drawable.ic_tray_more);moreButton.setId(R.id.tray_more);
        moreButton.setOnClickListener(v->{more=!more;prefs.edit().putBoolean(PREFIX+"more",more).apply();render();});
        addRow(actions,moreButton,action(Action.PIP,true),action(Action.DISCONNECT,true));
        resizeGrip=new View(context){
            private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas canvas){
                paint.setColor(ACCENT);paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(dp(3));paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                float right=getWidth()-dp(3),bottom=getHeight()-dp(3);
                android.graphics.Path edge=new android.graphics.Path();edge.moveTo(right-dp(19),bottom);edge.lineTo(right-dp(6),bottom);edge.quadTo(right,bottom,right,bottom-dp(6));edge.lineTo(right,bottom-dp(19));canvas.drawPath(edge,paint);
                paint.setStrokeWidth(dp(1));canvas.drawLine(right-dp(13),bottom-dp(5),right-dp(5),bottom-dp(13),paint);
            }
        };
        resizeGrip.setId(R.id.tray_resize);resizeGrip.setOnTouchListener(this::resize);
        panelFrame.addView(resizeGrip,new FrameLayout.LayoutParams(dp(28),dp(28),Gravity.BOTTOM|Gravity.RIGHT));
        handle=iconButton(R.drawable.ic_tray_open);handle.setId(R.id.tray_toggle);handle.setBackground(new android.graphics.drawable.InsetDrawable(surface(ACCENT,8,ACCENT_INK),dp(HANDLE_TOUCH_DP-HANDLE_VISIBLE_DP),0,0,0));
        handle.setPadding(dp(HANDLE_TOUCH_DP-HANDLE_VISIBLE_DP+2),dp(8),dp(2),dp(8));handle.setColorFilter(ACCENT_INK);
        handle.setOnClickListener(v->setOpen(!open));handle.setOnTouchListener(this::dragHandle);
        addView(handle,new LayoutParams(dp(HANDLE_TOUCH_DP),dp(56)));render();
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout row(){LinearLayout v=new LinearLayout(getContext());v.setOrientation(LinearLayout.HORIZONTAL);return v;}
    private LinearLayout column(){LinearLayout v=new LinearLayout(getContext());v.setOrientation(LinearLayout.VERTICAL);return v;}
    private GradientDrawable background(int color,int radius){return surface(color,radius,OUTLINE);}
    private GradientDrawable surface(int color,int radius,int outline){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));d.setStroke(dp(1),outline);return d;}
    private ImageButton iconButton(int icon){ImageButton b=new ImageButton(getContext());b.setImageResource(icon);b.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);b.setPadding(dp(10),dp(8),dp(10),dp(8));b.setBackground(background(0xff2b4658,10));return b;}
    private Button textButton(int icon){Button b=new Button(getContext());b.setAllCaps(false);b.setTextSize(12);b.setTextColor(0xfff3faff);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(0);b.setMinimumHeight(0);b.setPadding(dp(6),0,dp(6),0);b.setMaxLines(2);b.setAutoSizeTextTypeUniformWithConfiguration(8,12,1,android.util.TypedValue.COMPLEX_UNIT_SP);b.setGravity(Gravity.CENTER);b.setBackground(background(0xff2b4658,10));
        setButtonIcon(b,icon);b.setCompoundDrawablePadding(dp(3));return b;}
    private void setButtonIcon(Button button,int icon){Drawable image=getContext().getDrawable(icon);image.setBounds(0,0,dp(18),dp(18));button.setCompoundDrawablesRelative(image,null,null,null);}
    private void addRow(LinearLayout parent,View... views){LinearLayout row=row();LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,dp(44));rp.topMargin=dp(6);parent.addView(row,rp);for(int i=0;i<views.length;i++){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);if(i<views.length-1)lp.rightMargin=dp(4);row.addView(views[i],lp);}}
    private View action(Action action,boolean iconOnly){View v=iconOnly?iconButton(icon(action)):textButton(icon(action));v.setId(id(action));buttons.put(action,v);
        boolean local=action==Action.ZOOM_IN||action==Action.ZOOM_OUT||action==Action.FIT||action==Action.ACTUAL||action==Action.PIP||action==Action.DISCONNECT;
        v.setEnabled(local||!viewOnly);v.setAlpha(v.isEnabled()?1f:.4f);
        if(action==Action.ACTUAL){Button b=(Button)v;b.setCompoundDrawablesRelative(null,null,null,null);b.setCompoundDrawablePadding(0);b.setMaxLines(1);}
        if(action==Action.DISCONNECT){if(v instanceof Button)((Button)v).setTextColor(0xffffd2c8);else ((ImageButton)v).setColorFilter(0xffffd2c8);v.setBackground(surface(0xff482e38,10,0xffc48f97));}
        v.setOnClickListener(w->listener.action(action));return v;
    }
    void setZoomLabel(String value){if(!android.text.TextUtils.equals(percent.getText(),value))percent.setText(value);}
    void setOpen(boolean value){openingFromHandle=value&&!open;open=value;prefs.edit().putBoolean(PREFIX+"open",open).apply();render();}
    private void render(){panelFrame.setVisibility(open||pinned?VISIBLE:GONE);handle.setVisibility(pinned?GONE:VISIBLE);moreActions.setVisibility(more?VISIBLE:GONE);moreButton.setImageResource(more?R.drawable.ic_tray_less:R.drawable.ic_tray_more);
        refreshTexts();requestLayout();}
    void refreshTexts(){resizeGrip.setContentDescription(UiText.text(R.string.tray_resize));title.setContentDescription(UiText.text(R.string.tray_drag));pin.setContentDescription(UiText.text(pinned?R.string.tray_unpin:R.string.tray_pin));pin.setTooltipText(pin.getContentDescription());pin.setColorFilter(pinned?ACCENT_INK:0xfff3faff);pin.setBackground(new android.graphics.drawable.InsetDrawable(pinned?surface(ACCENT,6,ACCENT_INK):background(0xff2b4658,6),dp(5),dp(3),dp(5),dp(3)));
        handle.setImageResource(open?(leftEdge?R.drawable.ic_tray_open:R.drawable.ic_tray_close):(leftEdge?R.drawable.ic_tray_close:R.drawable.ic_tray_open));
        int outside=dp(HANDLE_TOUCH_DP-HANDLE_VISIBLE_DP);handle.setBackground(new android.graphics.drawable.InsetDrawable(surface(ACCENT,8,ACCENT_INK),leftEdge?0:outside,0,leftEdge?outside:0,0));handle.setPadding(leftEdge?dp(2):outside+dp(2),dp(8),leftEdge?outside+dp(2):dp(2),dp(8));handle.setContentDescription(UiText.text(open?R.string.quick_actions_close:R.string.quick_actions_open));handle.setTooltipText(handle.getContentDescription());
        moreButton.setContentDescription(UiText.text(more?R.string.tray_less:R.string.tray_more));moreButton.setTooltipText(moreButton.getContentDescription());
        for(Map.Entry<Action,View> entry:buttons.entrySet()){String label=UiText.text(label(entry.getKey()));View v=entry.getValue();if(v instanceof Button)((Button)v).setText(label);v.setContentDescription(label);v.setTooltipText(label);}
    }
    @Override protected void onMeasure(int width,int height){
        int w=MeasureSpec.getSize(width),h=MeasureSpec.getSize(height);
        float availableWidth=Math.max(1,w-(pinned?0:dp(HANDLE_TOUCH_DP+PANEL_GAP_DP)));
        renderScale=Math.min(trayScale,availableWidth/dp(BASE_WIDTH_DP));
        int nextLimit=Math.max(0,(int)Math.floor(h/renderScale)-dp(46));
        if(contentLimit!=nextLimit){contentLimit=nextLimit;scroll.requestLayout();}
        panel.setScaleX(renderScale);panel.setScaleY(renderScale);
        super.onMeasure(width,height);
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        super.onLayout(changed,l,t,r,b);
        if(legacyEdge&&getWidth()>0){
            if(open&&!pinned&&anchorX>=0)anchorX=Math.max(0,anchorX-dp(HANDLE_TOUCH_DP+PANEL_GAP_DP)/(float)getWidth());
            prefs.edit().putFloat(PREFIX+"handleY",handleY).putBoolean(PREFIX+"left",leftEdge).putFloat(PREFIX+"anchorX",anchorX).apply();legacyEdge=false;
        }
        positionHandle(draggingHandle?handle.getTranslationY():handleY<0?(getHeight()-handle.getHeight())/2f:handleY*getHeight());
        if(openingFromHandle || anchorY<0){
            position(leftEdge?dp(HANDLE_TOUCH_DP+PANEL_GAP_DP):getWidth()-dp(HANDLE_TOUCH_DP+PANEL_GAP_DP)-dock.getWidth(),handle.getTranslationY());
            if(openingFromHandle){savePosition();openingFromHandle=false;}
        }else position(resizing?resizeX:dragging?dock.getTranslationX():anchorX*getWidth()-dock.getWidth(),resizing?resizeY:dragging?dock.getTranslationY():anchorY*getHeight());
        if(resizeFinishing){savePosition();resizing=false;resizeFinishing=false;}
    }
    private boolean resize(View view,MotionEvent event){
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                // Only the outer border grabs; touches inside continue to the action below.
                if(event.getX()<view.getWidth()-dp(10)&&event.getY()<view.getHeight()-dp(10))return false;
                downX=event.getRawX();downY=event.getRawY();resizeX=dock.getTranslationX();resizeY=dock.getTranslationY();
                resizeWidth=panelFrame.getWidth();resizeHeight=panelFrame.getHeight();resizeScale=renderScale;resizing=true;resizeFinishing=false;
                getParent().requestDisallowInterceptTouchEvent(true);return true;
            case MotionEvent.ACTION_MOVE:updateSize(event);return true;
            case MotionEvent.ACTION_UP:updateSize(event);resizeFinishing=true;requestLayout();return true;
            case MotionEvent.ACTION_CANCEL:resizeFinishing=true;requestLayout();return true;
            default:return true;
        }
    }
    private void updateSize(MotionEvent event){
        float reserve=pinned||leftEdge?0:dp(HANDLE_TOUCH_DP+PANEL_GAP_DP);
        float maxWidth=Math.max(0,getWidth()-resizeX-reserve),maxHeight=Math.max(0,getHeight()-resizeY);
        float dx=event.getRawX()-downX,dy=event.getRawY()-downY;
        float ratio=1+(dx*resizeWidth+dy*resizeHeight)/(resizeWidth*resizeWidth+resizeHeight*resizeHeight);
        float maxScale=Math.min(MAX_SCALE,Math.min(maxWidth/resizeWidth,maxHeight/resizeHeight)*resizeScale);
        trayScale=Math.min(maxScale,Math.max(MIN_SCALE,resizeScale*ratio));panelFrame.requestLayout();
    }
    void outsideDown(float rawX,float rawY){
        if(!open||pinned)return;
        if(!contains(dock,rawX,rawY)&&!contains(handle,rawX,rawY))setOpen(false);
    }
    private boolean contains(View view,float x,float y){int[] location=new int[2];view.getLocationOnScreen(location);return view.getVisibility()==VISIBLE&&x>=location[0]&&x<location[0]+view.getWidth()&&y>=location[1]&&y<location[1]+view.getHeight();}
    private void positionHandle(float y){handle.setTranslationX(leftEdge?0:Math.max(0,getWidth()-handle.getWidth()));handle.setTranslationY(Math.max(0,Math.min(Math.max(0,getHeight()-handle.getHeight()),y)));}
    private void moveHandle(MotionEvent event){
        int[] location=new int[2];getLocationOnScreen(location);float x=event.getRawX()-location[0];boolean side=leftEdge;
        if(x<getWidth()*.35f)side=true;else if(x>getWidth()*.65f)side=false;
        if(side!=leftEdge){leftEdge=side;refreshTexts();}
        positionHandle(startY+event.getRawY()-downY);
    }
    private void saveHandle(){handleY=getHeight()>0?handle.getTranslationY()/getHeight():-1;prefs.edit().putBoolean(PREFIX+"left",leftEdge).putFloat(PREFIX+"handleY",handleY).apply();}
    private boolean dragHandle(View view,MotionEvent event){switch(event.getActionMasked()){
        case MotionEvent.ACTION_DOWN:downX=event.getRawX();downY=event.getRawY();startY=handle.getTranslationY();draggingHandle=false;return true;
        case MotionEvent.ACTION_MOVE:
            if(!draggingHandle&&Math.hypot(event.getRawX()-downX,event.getRawY()-downY)>slop){draggingHandle=true;setOpen(false);}
            if(draggingHandle){getParent().requestDisallowInterceptTouchEvent(true);moveHandle(event);}return true;
        case MotionEvent.ACTION_UP:
            if(draggingHandle||Math.hypot(event.getRawX()-downX,event.getRawY()-downY)>slop){moveHandle(event);saveHandle();}else view.performClick();draggingHandle=false;return true;
        case MotionEvent.ACTION_CANCEL:if(draggingHandle)saveHandle();draggingHandle=false;return true;
        default:return true;
    }}
    private void position(float x,float y){dock.setTranslationX(Math.max(0,Math.min(Math.max(0,getWidth()-dock.getWidth()),x)));dock.setTranslationY(Math.max(0,Math.min(Math.max(0,getHeight()-dock.getHeight()),y)));}
    private boolean drag(View view,MotionEvent e){switch(e.getActionMasked()){
        case MotionEvent.ACTION_DOWN:downX=e.getRawX();downY=e.getRawY();startX=dock.getTranslationX();startY=dock.getTranslationY();dragging=false;return true;
        case MotionEvent.ACTION_MOVE:float dx=e.getRawX()-downX,dy=e.getRawY()-downY;if(!dragging&&Math.hypot(dx,dy)>slop)dragging=true;if(dragging){getParent().requestDisallowInterceptTouchEvent(true);position(startX+dx,startY+dy);}return true;
        case MotionEvent.ACTION_UP:if(dragging||Math.hypot(e.getRawX()-downX,e.getRawY()-downY)>slop){position(startX+e.getRawX()-downX,startY+e.getRawY()-downY);savePosition();dragging=false;}else view.performClick();return true;
        case MotionEvent.ACTION_CANCEL:if(dragging)savePosition();dragging=false;return true;
        default:return true;
    }}
    private void savePosition(){if(getWidth()==0||getHeight()==0)return;anchorX=(dock.getTranslationX()+dock.getWidth())/getWidth();anchorY=dock.getTranslationY()/getHeight();prefs.edit().putFloat(PREFIX+"anchorX",anchorX).putFloat(PREFIX+"anchorY",anchorY).putFloat(PREFIX+"scale",trayScale).remove(PREFIX+"widthDp").remove(PREFIX+"heightDp").apply();}
    private static int id(Action a){switch(a){case BACK:return R.id.tray_back;case HOME:return R.id.tray_home;case RECENTS:return R.id.tray_recents;case LEFT:return R.id.tray_left;case RIGHT:return R.id.tray_right;case ZOOM_OUT:return R.id.tray_zoom_out;case ZOOM_IN:return R.id.tray_zoom_in;case FIT:return R.id.tray_fit;case ACTUAL:return R.id.tray_actual;case NOTIFICATIONS:return R.id.tray_notifications;case SETTINGS:return R.id.tray_settings;case TEXT:return R.id.tray_text;case PIP:return R.id.tray_pip;case SCREEN_OFF:return R.id.tray_screen_off;case SCREEN_ON:return R.id.tray_screen_on;case POWER:return R.id.tray_power;default:return R.id.tray_disconnect;}}
    private static int label(Action a){switch(a){case BACK:return R.string.tray_back;case HOME:return R.string.tray_home;case RECENTS:return R.string.recent_apps;case LEFT:return R.string.rotate_left;case RIGHT:return R.string.rotate_right;case ZOOM_OUT:return R.string.zoom_out;case ZOOM_IN:return R.string.zoom_in;case FIT:return R.string.fit_to_screen;case ACTUAL:return R.string.actual_size;case NOTIFICATIONS:return R.string.tray_notifications;case SETTINGS:return R.string.tray_settings;case TEXT:return R.string.tray_text;case PIP:return R.string.tray_pip;case SCREEN_OFF:return R.string.tray_screen_off;case SCREEN_ON:return R.string.tray_screen_on;case POWER:return R.string.tray_power;default:return R.string.disconnect;}}
    private static int icon(Action a){switch(a){case BACK:return R.drawable.ic_back;case HOME:return R.drawable.ic_home;case RECENTS:return R.drawable.ic_recents;case LEFT:return R.drawable.ic_tray_rotate_left;case RIGHT:return R.drawable.ic_tray_rotate_right;case ZOOM_OUT:return R.drawable.ic_tray_minus;case ZOOM_IN:return R.drawable.ic_tray_plus;case FIT:return R.drawable.ic_tray_fit;case ACTUAL:return R.drawable.ic_tray_actual;case NOTIFICATIONS:return R.drawable.ic_tray_bell;case SETTINGS:return R.drawable.ic_settings;case TEXT:return R.drawable.ic_keyboard;case PIP:return R.drawable.ic_tray_pip;case SCREEN_OFF:return R.drawable.ic_tray_moon;case SCREEN_ON:return R.drawable.ic_tray_sun;case POWER:return R.drawable.ic_tray_power;default:return R.drawable.ic_disconnect;}}
}
