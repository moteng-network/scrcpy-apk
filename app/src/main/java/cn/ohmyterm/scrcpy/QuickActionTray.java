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
    private final SharedPreferences prefs;
    private final Listener listener;
    private final boolean viewOnly;
    private final LinearLayout dock, panel, moreActions;
    private final TextView title, percent, screenHint;
    private final ImageButton handle, pin;
    private final Button moreButton;
    private final Map<Action,View> buttons=new EnumMap<>(Action.class);
    private boolean open,pinned,more,dragging,screenOff;
    private float anchorX,anchorY,startX,startY,downX,downY;
    private final int slop;
    private int contentLimit;

    QuickActionTray(Context context,SharedPreferences prefs,boolean viewOnly,Listener listener) {
        super(context);this.prefs=prefs;this.viewOnly=viewOnly;this.listener=listener;
        setId(R.id.quick_tray);setClipChildren(false);
        open=prefs.getBoolean(PREFIX+"open",false);pinned=prefs.getBoolean(PREFIX+"pinned",false);more=prefs.getBoolean(PREFIX+"more",false);
        anchorX=prefs.getFloat(PREFIX+"anchorX",1f);anchorY=prefs.getFloat(PREFIX+"anchorY",-1f);
        slop=ViewConfiguration.get(context).getScaledTouchSlop();
        dock=row();dock.setGravity(Gravity.TOP);addView(dock,new LayoutParams(-2,-2));
        panel=column();panel.setPadding(dp(10),dp(10),dp(10),dp(10));panel.setBackground(background(0xf517232d,16));
        LinearLayout.LayoutParams panelParams=new LinearLayout.LayoutParams(dp(224),-2);panelParams.rightMargin=dp(6);dock.addView(panel,panelParams);
        LinearLayout header=row();header.setGravity(Gravity.CENTER_VERTICAL);
        title=new TextView(context);title.setId(R.id.tray_drag);title.setTextColor(0xffa2b3bf);title.setTextSize(12);title.setGravity(Gravity.CENTER_VERTICAL);
        title.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_tray_drag,0,0,0);title.setCompoundDrawablePadding(dp(6));
        header.addView(title,new LinearLayout.LayoutParams(0,dp(44),1));title.setOnTouchListener(this::drag);
        pin=iconButton(R.drawable.ic_tray_pin);pin.setId(R.id.tray_pin);header.addView(pin,new LinearLayout.LayoutParams(dp(44),dp(44)));
        pin.setOnClickListener(v->{pinned=!pinned;prefs.edit().putBoolean(PREFIX+"pinned",pinned).apply();render();});panel.addView(header);
        ScrollView scroll=new ScrollView(context){@Override protected void onMeasure(int w,int h){super.onMeasure(w,MeasureSpec.makeMeasureSpec(contentLimit,MeasureSpec.AT_MOST));}};
        scroll.setId(R.id.tray_scroll);scroll.setFillViewport(false);panel.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout actions=column();scroll.addView(actions);
        addRow(actions,action(Action.BACK,true),action(Action.HOME,true),action(Action.RECENTS,true));
        addRow(actions,action(Action.LEFT,false),action(Action.RIGHT,false));
        percent=new TextView(context);percent.setTextColor(0xffedf5f7);percent.setTextSize(13);percent.setGravity(Gravity.CENTER);percent.setText("100%");percent.setId(R.id.tray_zoom_percent);
        addRow(actions,action(Action.ZOOM_OUT,true),percent,action(Action.ZOOM_IN,true));
        addRow(actions,action(Action.FIT,false),action(Action.ACTUAL,false));
        moreActions=column();actions.addView(moreActions,new LinearLayout.LayoutParams(-1,-2));
        addRow(moreActions,action(Action.NOTIFICATIONS,false),action(Action.SETTINGS,false));
        addRow(moreActions,action(Action.TEXT,false),action(Action.PIP,false));
        addRow(moreActions,action(Action.SCREEN_OFF,false),action(Action.SCREEN_ON,false));
        screenHint=new TextView(context);screenHint.setTextColor(0xffa2b3bf);screenHint.setTextSize(10);screenHint.setPadding(0,dp(4),0,0);moreActions.addView(screenHint);
        addRow(moreActions,action(Action.POWER,false));
        moreButton=textButton(R.drawable.ic_tray_more);moreButton.setId(R.id.tray_more);
        moreButton.setOnClickListener(v->{more=!more;prefs.edit().putBoolean(PREFIX+"more",more).apply();render();});
        addRow(actions,moreButton,action(Action.DISCONNECT,false));
        handle=iconButton(R.drawable.ic_tray_open);handle.setId(R.id.tray_toggle);handle.setBackground(background(0xe617232d,9));
        handle.setOnClickListener(v->setOpen(!open));handle.setOnTouchListener(this::drag);
        dock.addView(handle,new LinearLayout.LayoutParams(dp(32),dp(56)));render();
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout row(){LinearLayout v=new LinearLayout(getContext());v.setOrientation(LinearLayout.HORIZONTAL);return v;}
    private LinearLayout column(){LinearLayout v=new LinearLayout(getContext());v.setOrientation(LinearLayout.VERTICAL);return v;}
    private GradientDrawable background(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private ImageButton iconButton(int icon){ImageButton b=new ImageButton(getContext());b.setImageResource(icon);b.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);b.setPadding(dp(10),dp(8),dp(10),dp(8));b.setBackground(background(0xff243642,10));return b;}
    private Button textButton(int icon){Button b=new Button(getContext());b.setAllCaps(false);b.setTextSize(12);b.setTextColor(0xffedf5f7);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(0);b.setMinimumHeight(0);b.setPadding(dp(6),0,dp(6),0);b.setMaxLines(2);b.setGravity(Gravity.CENTER);b.setBackground(background(0xff243642,10));
        setButtonIcon(b,icon);b.setCompoundDrawablePadding(dp(3));return b;}
    private void setButtonIcon(Button button,int icon){Drawable image=getContext().getDrawable(icon);image.setBounds(0,0,dp(18),dp(18));button.setCompoundDrawablesRelative(image,null,null,null);}
    private void addRow(LinearLayout parent,View... views){LinearLayout row=row();LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,dp(44));rp.topMargin=dp(6);parent.addView(row,rp);for(int i=0;i<views.length;i++){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);if(i<views.length-1)lp.rightMargin=dp(4);row.addView(views[i],lp);}}
    private View action(Action action,boolean iconOnly){View v=iconOnly?iconButton(icon(action)):textButton(icon(action));v.setId(id(action));buttons.put(action,v);
        boolean local=action==Action.ZOOM_IN||action==Action.ZOOM_OUT||action==Action.FIT||action==Action.ACTUAL||action==Action.PIP||action==Action.DISCONNECT;
        v.setEnabled(local||!viewOnly);v.setAlpha(v.isEnabled()?1f:.4f);
        if(action==Action.NOTIFICATIONS && v instanceof Button){Button b=(Button)v;b.setMaxLines(1);b.setAutoSizeTextTypeUniformWithConfiguration(10,12,1,android.util.TypedValue.COMPLEX_UNIT_SP);}
        if(action==Action.DISCONNECT){((Button)v).setTextColor(0xffffb6aa);v.setBackground(background(0xff352a31,10));}
        v.setOnClickListener(w->{if(action==Action.SCREEN_OFF)screenOff=true;else if(action==Action.SCREEN_ON||action==Action.POWER)screenOff=false;refreshTexts();listener.action(action);});return v;
    }
    void setZoomLabel(String value){if(!android.text.TextUtils.equals(percent.getText(),value))percent.setText(value);}
    void setOpen(boolean value){open=value;prefs.edit().putBoolean(PREFIX+"open",open).apply();render();}
    private void render(){panel.setVisibility(open||pinned?VISIBLE:GONE);handle.setVisibility(pinned?GONE:VISIBLE);moreActions.setVisibility(more?VISIBLE:GONE);setButtonIcon(moreButton,more?R.drawable.ic_tray_less:R.drawable.ic_tray_more);
        LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)panel.getLayoutParams();lp.rightMargin=pinned?0:dp(6);panel.setLayoutParams(lp);refreshTexts();requestLayout();}
    void refreshTexts(){title.setText(UiText.text(R.string.tray_title));title.setContentDescription(UiText.text(R.string.tray_drag));pin.setContentDescription(UiText.text(pinned?R.string.tray_unpin:R.string.tray_pin));pin.setTooltipText(pin.getContentDescription());pin.setAlpha(pinned?1f:.6f);pin.setBackground(background(pinned?0xff244c4a:0xff243642,10));
        handle.setImageResource(open?R.drawable.ic_tray_close:R.drawable.ic_tray_open);handle.setContentDescription(UiText.text(open?R.string.quick_actions_close:R.string.quick_actions_open));handle.setTooltipText(handle.getContentDescription());
        moreButton.setText(UiText.text(more?R.string.tray_less:R.string.tray_more));moreButton.setContentDescription(moreButton.getText());
        screenHint.setText(UiText.text(screenOff?R.string.tray_screen_off_requested:R.string.tray_screen_hint));
        for(Map.Entry<Action,View> entry:buttons.entrySet()){String label=UiText.text(label(entry.getKey()));View v=entry.getValue();if(v instanceof Button)((Button)v).setText(label);v.setContentDescription(label);v.setTooltipText(label);}
    }
    @Override protected void onMeasure(int width,int height){int w=MeasureSpec.getSize(width),h=MeasureSpec.getSize(height);contentLimit=Math.max(0,h-dp(64));
        LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)panel.getLayoutParams();int panelWidth=Math.max(0,Math.min(dp(224),w-(pinned?0:dp(38))));if(lp.width!=panelWidth){lp.width=panelWidth;panel.setLayoutParams(lp);}super.onMeasure(width,height);}
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){super.onLayout(changed,l,t,r,b);position(dragging?dock.getTranslationX():anchorX*getWidth()-dock.getWidth(),dragging?dock.getTranslationY():anchorY<0?(getHeight()-dock.getHeight())/2f:anchorY*getHeight());}
    private void position(float x,float y){dock.setTranslationX(Math.max(0,Math.min(Math.max(0,getWidth()-dock.getWidth()),x)));dock.setTranslationY(Math.max(0,Math.min(Math.max(0,getHeight()-dock.getHeight()),y)));}
    private boolean drag(View view,MotionEvent e){switch(e.getActionMasked()){
        case MotionEvent.ACTION_DOWN:downX=e.getRawX();downY=e.getRawY();startX=dock.getTranslationX();startY=dock.getTranslationY();dragging=false;return true;
        case MotionEvent.ACTION_MOVE:float dx=e.getRawX()-downX,dy=e.getRawY()-downY;if(!dragging&&Math.hypot(dx,dy)>slop)dragging=true;if(dragging){getParent().requestDisallowInterceptTouchEvent(true);position(startX+dx,startY+dy);}return true;
        case MotionEvent.ACTION_UP:if(dragging||Math.hypot(e.getRawX()-downX,e.getRawY()-downY)>slop){position(startX+e.getRawX()-downX,startY+e.getRawY()-downY);savePosition();dragging=false;}else view.performClick();return true;
        case MotionEvent.ACTION_CANCEL:if(dragging)savePosition();dragging=false;return true;
        default:return true;
    }}
    private void savePosition(){if(getWidth()==0||getHeight()==0)return;anchorX=(dock.getTranslationX()+dock.getWidth())/getWidth();anchorY=dock.getTranslationY()/getHeight();prefs.edit().putFloat(PREFIX+"anchorX",anchorX).putFloat(PREFIX+"anchorY",anchorY).apply();}
    private static int id(Action a){switch(a){case BACK:return R.id.tray_back;case HOME:return R.id.tray_home;case RECENTS:return R.id.tray_recents;case LEFT:return R.id.tray_left;case RIGHT:return R.id.tray_right;case ZOOM_OUT:return R.id.tray_zoom_out;case ZOOM_IN:return R.id.tray_zoom_in;case FIT:return R.id.tray_fit;case ACTUAL:return R.id.tray_actual;case NOTIFICATIONS:return R.id.tray_notifications;case SETTINGS:return R.id.tray_settings;case TEXT:return R.id.tray_text;case PIP:return R.id.tray_pip;case SCREEN_OFF:return R.id.tray_screen_off;case SCREEN_ON:return R.id.tray_screen_on;case POWER:return R.id.tray_power;default:return R.id.tray_disconnect;}}
    private static int label(Action a){switch(a){case BACK:return R.string.tray_back;case HOME:return R.string.tray_home;case RECENTS:return R.string.recent_apps;case LEFT:return R.string.rotate_left;case RIGHT:return R.string.rotate_right;case ZOOM_OUT:return R.string.zoom_out;case ZOOM_IN:return R.string.zoom_in;case FIT:return R.string.fit_to_screen;case ACTUAL:return R.string.actual_size;case NOTIFICATIONS:return R.string.tray_notifications;case SETTINGS:return R.string.tray_settings;case TEXT:return R.string.tray_text;case PIP:return R.string.tray_pip;case SCREEN_OFF:return R.string.tray_screen_off;case SCREEN_ON:return R.string.tray_screen_on;case POWER:return R.string.tray_power;default:return R.string.disconnect;}}
    private static int icon(Action a){switch(a){case BACK:return R.drawable.ic_back;case HOME:return R.drawable.ic_home;case RECENTS:return R.drawable.ic_recents;case LEFT:return R.drawable.ic_tray_rotate_left;case RIGHT:return R.drawable.ic_tray_rotate_right;case ZOOM_OUT:return R.drawable.ic_tray_minus;case ZOOM_IN:return R.drawable.ic_tray_plus;case FIT:return R.drawable.ic_tray_fit;case ACTUAL:return R.drawable.ic_tray_actual;case NOTIFICATIONS:return R.drawable.ic_tray_bell;case SETTINGS:return R.drawable.ic_settings;case TEXT:return R.drawable.ic_keyboard;case PIP:return R.drawable.ic_tray_pip;case SCREEN_OFF:return R.drawable.ic_tray_moon;case SCREEN_ON:return R.drawable.ic_tray_sun;case POWER:return R.drawable.ic_tray_power;default:return R.drawable.ic_disconnect;}}
}
