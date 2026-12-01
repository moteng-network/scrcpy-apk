package cn.ohmyterm.scrcpy;

import android.app.Activity;
import android.app.Dialog;
import android.app.PictureInPictureParams;
import android.animation.ObjectAnimator;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.content.SharedPreferences;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.BroadcastReceiver;
import android.app.PendingIntent;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.net.Uri;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Rational;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.Spinner;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private static final int BG = 0xff0d141b, CARD = 0xff17232d, TEXT = 0xffedf5f7;
    private static final int MUTED = 0xff96aab9, ACCENT = 0xff80e2c3;
    private SharedPreferences prefs;
    private EditText host, port, size, bitrate, fps,proxyHost,proxyPort,proxyUsername,proxyPassword;
    private Switch proxyEnabled;
    private Button proxyType;
    private ImageButton proxyToggle;
    private LinearLayout proxyPanel;
    private boolean proxyExpanded;
    private String proxyScheme="socks5";
    private Spinner codec;
    private Switch viewOnly, stayAwake, showNavigation, forwardAudio, forwardMic, syncRotation;
    private Profile permissionProfile;
    private UsbManager usbManager;
    private UsbDevice selectedUsb,activeUsb;
    private String connectionType="tcp";
    private LinearLayout networkAddress,usbAddress;
    private TextView networkHint,usbHint;
    private Button transportPicker,usbPicker,pairButton;
    private PairingDialog pairingDialog;
    private Profile pendingUsbProfile;
    private PendingIntent usbPermission;
    private Uri usbPermissionUri;
    private boolean resumed,usbGranted;
    private final BroadcastReceiver usbEvents=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){handleUsbEvent(intent);}
    };
    private boolean permissionForRuntimeMic;
    private int permissionGeneration;
    private Dialog settingsDialog, appSettingsDialog;
    private android.widget.PopupWindow choicePopup;
    private final java.util.Map<String,Switch> runtimeSwitches=new java.util.HashMap<>();
    private boolean updatingRuntime;
    private Button qualityButton;
    private ScrollView formScroll;
    private String connectedDevice;
    private Profile profile;
    private ScrcpySession session;
    private boolean mirroring;
    private int generation, videoWidth, videoHeight;
    // Keep the session for a short while after the activity leaves the
    // foreground, so an app switch does not tear down the connection.
    private final Handler lifecycleHandler = new Handler(Looper.getMainLooper());
    private boolean backgrounded;
    private final Runnable backgroundDisconnect = () -> {
        if (mirroring && backgrounded) disconnect(UiText.text(R.string.background_disconnected));
    };
    private Profile reconnectProfile;
    private boolean reconnectPending;
    private boolean inPip;
    private boolean keepAliveStarted;
    private AudioTrack keepAliveAudio;
    private ObjectAnimator panHintAnimator;
    private View panHintView;
    private TextView displayTooltip;
    private final Runnable dismissDisplayTooltip=this::hideDisplayTooltip;
    private FrameLayout videoArea;
    private TextureView surface;
    private Surface videoSurface;
    private ZoomSlider zoomSlider;
    private QuickActionTray quickTray;
    private float zoom = 1f, panX, panY;
    private TextView connectionStatus, configLabel;
    private String errorMessage;
    private RemoteInputView remoteInput;
    private LinearLayout mirrorBody, navigation, mirrorActions;
    private FrameLayout mirrorRoot, dock;
    private SafeRail statusRail, controlRail;
    private final java.util.List<View> navigationKeys = new java.util.ArrayList<>();
    private final java.util.List<View> actionKeys = new java.util.ArrayList<>();
    private boolean landscapeLayout;
    private int safeLeft, safeRight, safeTop, safeBottom;
    private RemoteKeyboard remoteKeyboard;
    private ImageButton keyboardToggle;
    private boolean keyboardVisible;
    private Dialog disconnectDialog, textDialog;
    private android.window.OnBackInvokedCallback remoteBackCallback;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("connections", MODE_PRIVATE);
        UiText.init(this,prefs.getString("language","system"));
        usbManager=(UsbManager)getSystemService(USB_SERVICE);
        IntentFilter usbFilter=new IntentFilter(getPackageName()+".USB_PERMISSION");
        usbFilter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);usbFilter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        // RECEIVER_NOT_EXPORTED is API 33's flag; the overload itself is available on API 26.
        registerUsbReceiver(usbFilter);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        showForm();
        usbAttachedIntent(getIntent());
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    @android.annotation.SuppressLint("WrongConstant")
    private void registerUsbReceiver(IntentFilter filter){registerReceiver(usbEvents,filter,Build.VERSION.SDK_INT>=33?4:0);}
    private GradientDrawable background(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private TextView label(String text, int sp, int color) {
        TextView t = new TextView(this); t.setText(text); t.setTextSize(sp); t.setTextColor(color);
        t.setFontFeatureSettings("kern"); return t;
    }
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l;
    }
    private void gap(LinearLayout l, int height) { l.addView(new View(this), new LinearLayout.LayoutParams(1, dp(height))); }
    private void add(LinearLayout parent, View view, int height) {
        parent.addView(view, new LinearLayout.LayoutParams(-1, height < 0 ? height : dp(height)));
    }
    private Button button(String text, boolean primary) {
        Button b = new Button(this); b.setText(text); b.setTextSize(14); b.setAllCaps(false);
        b.setTextColor(primary ? BG : TEXT); b.setTypeface(null, Typeface.BOLD);
        b.setBackground(background(primary ? ACCENT : 0xff243642, 14));
        b.setStateListAnimator(null); b.setMinHeight(0); b.setMinimumHeight(0); b.setPadding(dp(12), 0, dp(12), 0);
        return b;
    }
    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = column(); c.setBackground(background(CARD, 18)); c.setPadding(dp(14), dp(14), dp(14), dp(14));
        add(parent, c, -2); return c;
    }
    private EditText field(LinearLayout parent,String title,String value,boolean numeric){return field(parent,title,value,numeric,false);}
    private EditText field(LinearLayout parent, String title, String value, boolean numeric,boolean localIPs) {
        add(parent, label(title, 11, MUTED), -2); gap(parent, 4);
        EditText e = localIPs?new android.widget.AutoCompleteTextView(this){
            @Override public boolean enoughToFilter(){return true;}
            @Override protected void performFiltering(CharSequence text,int keyCode){if(isPopupShowing())dismissDropDown();}
        }:new EditText(this); e.setText(value); e.setTextColor(TEXT); e.setTextSize(16);
        e.setSingleLine(true); e.setSelectAllOnFocus(true); e.setPadding(dp(12), 0, dp(12), 0);
        e.setBackground(background(0xff0e1921, 10));
        e.setInputType(numeric ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        e.setContentDescription(title); add(parent, e, 44);
        if(localIPs){android.widget.AutoCompleteTextView menu=(android.widget.AutoCompleteTextView)e;
            Runnable show=()->{if(!menu.isFocused()||!menu.isAttachedToWindow())return;java.util.List<String> addresses=LocalAddresses.list();android.util.Log.d("ScrcpyLocalIPs","available="+addresses.size());
                android.widget.ArrayAdapter<String> adapter=new android.widget.ArrayAdapter<String>(this,android.R.layout.simple_dropdown_item_1line,addresses){
                    @Override public View getView(int position,View convert,ViewGroup group){TextView row=(TextView)super.getView(position,convert,group);row.setTextColor(TEXT);row.setTextSize(12);row.setMaxLines(2);row.setPadding(dp(12),dp(10),dp(12),dp(10));row.setBackgroundColor(CARD);return row;}
                };
                menu.setAdapter(adapter);menu.setDropDownWidth(Math.min(dp(360),getResources().getDisplayMetrics().widthPixels-dp(32)));menu.showDropDown();
                menu.setOnItemClickListener((group,view,index,id)->{String label=addresses.get(index);menu.setText(label.substring(label.indexOf(" · ")+3),false);menu.setSelection(menu.getText().length());});
            };
            // A first tap can grant focus without dispatching onClick; post after native focus/IME handling.
            menu.setOnClickListener(v->{menu.removeCallbacks(show);menu.post(show);});
            menu.setOnTouchListener((v,event)->{if(event.getActionMasked()==android.view.MotionEvent.ACTION_UP && event.getEventTime()-event.getDownTime()<android.view.ViewConfiguration.getLongPressTimeout()){menu.removeCallbacks(show);menu.post(show);}return false;});
        }return e;
    }
    private void equal(LinearLayout r, View v, boolean last) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        if (!last) p.setMarginEnd(dp(10)); r.addView(v, p);
    }
    private Profile lastProfile() {
        try { return Profile.from(new JSONObject(prefs.getString("last", "{}"))); }
        catch (Exception e) { return new Profile(); }
    }
    private void showForm() {
        hideDisplayTooltip();
        cancelUsbPermission();selectedUsb=null;
        mirroring = false; generation++;
        updateSystemBack();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams attrs = getWindow().getAttributes();
            attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
            getWindow().setAttributes(attrs);
        }
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(true);
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) controller.show(WindowInsets.Type.systemBars());
        }
        profile = lastProfile();
        LinearLayout root = column(); root.setBackgroundColor(BG); setContentView(root);
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
            root.requestApplyInsets();
        }
        FrameLayout scrollArea=new FrameLayout(this);root.addView(scrollArea,new LinearLayout.LayoutParams(-1,0,1));
        ScrollView scroll = new ScrollView(this);formScroll=scroll;scroll.setId(R.id.form_scroll);scroll.setFillViewport(false);
        scroll.setScrollbarFadingEnabled(false);scrollArea.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        ScrollHintView hint=new ScrollHintView(this,scroll);hint.setId(R.id.scroll_hint);
        scrollArea.addView(hint,new FrameLayout.LayoutParams(-1,dp(48),Gravity.BOTTOM));
        Runnable updateHint=() -> hint.setVisibility(scroll.canScrollVertically(1)?View.VISIBLE:View.GONE);
        scroll.setOnScrollChangeListener((v,x,y,oldX,oldY) -> updateHint.run());
        scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> scroll.post(updateHint));
        LinearLayout page = column(); page.setPadding(dp(16), dp(14), dp(16), dp(12));
        scroll.addView(page, new ScrollView.LayoutParams(-1, -2));
        LinearLayout heading=row();TextView title=label(UiText.text(R.string.remote_control),22,TEXT);title.setTypeface(null,Typeface.BOLD);title.setSingleLine(true);
        heading.addView(title,new LinearLayout.LayoutParams(-2,-2));
        TextView brand=label("SCRCPY / ANDROID",8,ACCENT);brand.setSingleLine(true);brand.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams brandParams=new LinearLayout.LayoutParams(0,-1,1);brandParams.setMarginStart(dp(8));heading.addView(brand,brandParams);
        ImageButton settings=iconButton(R.drawable.ic_settings,UiText.text(R.string.app_settings));settings.setId(R.id.app_settings);
        settings.setPadding(dp(6),dp(6),dp(6),dp(6));heading.addView(settings,new LinearLayout.LayoutParams(dp(36),dp(32)));
        settings.setOnClickListener(v -> showAppSettings());add(page,heading,34);gap(page,12);
        if (errorMessage != null) {
            TextView error = label(errorMessage, 13, 0xffffb6aa); error.setPadding(dp(12), dp(10), dp(12), dp(10));
            error.setBackground(background(0xff37272b, 12)); add(page, error, -2); gap(page, 10); errorMessage = null;
        }
        LinearLayout device = card(page);
        configLabel=label(profile.name.isEmpty() ? UiText.text(R.string.connection_profile) : UiText.text(R.string.profile) + profile.name, 12, MUTED);
        add(device, configLabel, -2); gap(device, 8);
        LinearLayout configs = row();
        Button load = button(UiText.text(R.string.switch_profile), false), fresh=button(UiText.text(R.string.new_profile),false),save = button(UiText.text(R.string.save), false);
        fresh.setId(R.id.new_profile);save.setId(R.id.save_profile);
        for(Button b:new Button[]{load,fresh,save}){b.setTextSize(12);b.setPadding(dp(8),0,dp(8),0);}
        configIcon(fresh,R.drawable.ic_tray_plus);configIcon(save,R.drawable.ic_save);
        equal(configs, load, false);equal(configs,fresh,false); equal(configs, save, true);
        fresh.setOnClickListener(v->{persist(new Profile());proxyExpanded=false;showForm();});
        load.setHeight(dp(40));fresh.setHeight(dp(40)); save.setHeight(dp(40)); add(device, configs, -2); gap(device, 10);
        save.setOnClickListener(v -> saveProfile()); load.setOnClickListener(v -> loadProfiles());
        connectionType=profile.transport;
        LinearLayout transportRow=row();transportRow.addView(label(UiText.text(R.string.connection_method),12,MUTED),new LinearLayout.LayoutParams(0,-2,1));
        transportPicker=button("",false);transportPicker.setId(R.id.transport_picker);transportPicker.setTextSize(12);
        transportRow.addView(transportPicker,new LinearLayout.LayoutParams(-2,dp(36)));add(device,transportRow,36);gap(device,8);
        transportPicker.setOnClickListener(v -> choiceMenu(transportPicker,new String[]{UiText.text(R.string.network_adb),UiText.text(R.string.usb_adb)},connectionType.equals("usb")?1:0,index -> {
            cancelUsbPermission();connectionType=index==1?"usb":"tcp";updateTransportUi();
        }));
        LinearLayout address = row(); LinearLayout hostGroup = column(), portGroup = column();
        networkAddress=address;
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(0, -2, 1); hp.setMarginEnd(dp(10));
        address.addView(hostGroup, hp); address.addView(portGroup, new LinearLayout.LayoutParams(dp(80), -2));
        host = field(hostGroup, UiText.text(R.string.device_ip_hostname), profile.host, false,true); host.setHint(UiText.text(R.string.enter_device_address)); host.setHintTextColor(MUTED);
        port = field(portGroup, UiText.text(R.string.adb_port), "" + profile.port, true);
        proxyToggle=iconButton(R.drawable.ic_proxy,UiText.text(R.string.proxy));proxyToggle.setId(R.id.proxy_toggle);
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(dp(40),dp(44));pp.leftMargin=dp(6);pp.gravity=Gravity.BOTTOM;address.addView(proxyToggle,pp);add(device, address, -2);
        if(getResources().getConfiguration().screenWidthDp<360){
            address.removeView(portGroup);address.removeView(proxyToggle);address.setOrientation(LinearLayout.VERTICAL);hostGroup.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
            LinearLayout end=row();LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(-1,-2);ep.topMargin=dp(8);address.addView(end,ep);end.addView(portGroup,new LinearLayout.LayoutParams(0,-2,1));end.addView(proxyToggle,pp);
        }
        proxyExpanded=profile.proxy.enabled;buildProxyFields(device,profile.proxy);
        proxyToggle.setOnClickListener(v->{proxyExpanded=!proxyExpanded;updateProxyUi();});
        gap(device, 8);networkHint=label(UiText.text(R.string.allow_usb_debugging_on_the_remote_device_when_connecting_for_the),11,MUTED);add(device,networkHint,-2);
        pairButton=button(UiText.text(R.string.wireless_pairing),false);pairButton.setId(R.id.pair_open);add(device,pairButton,40);gap(device,8);
        pairButton.setOnClickListener(v -> {
            if(pairingDialog!=null)pairingDialog.close();
            pairingDialog=new PairingDialog(this,host.getText().toString().trim(),(pairedAddress,connectionPort) -> {
                host.setText(pairedAddress);port.setText(String.valueOf(connectionPort));
                try{Profile p=readForm();persist(p);connectProfile(p);}catch(Exception e){toast(UiText.error(e));}
            });
        });
        usbAddress=column();usbPicker=button("",false);usbPicker.setId(R.id.usb_device);usbPicker.setTextSize(14);usbPicker.setSingleLine(true);usbPicker.setEllipsize(android.text.TextUtils.TruncateAt.END);
        add(usbAddress,usbPicker,44);gap(usbAddress,8);usbHint=label("",11,MUTED);add(usbAddress,usbHint,-2);add(device,usbAddress,-2);
        usbPicker.setOnClickListener(v -> chooseUsbDevice());updateTransportUi();gap(page, 10);
        LinearLayout parameters = card(page);
        LinearLayout parameterHeading=row();
        TextView paramsTitle=label(UiText.text(R.string.video_controls),15,TEXT);paramsTitle.setTypeface(null,Typeface.BOLD);
        parameterHeading.addView(paramsTitle,new LinearLayout.LayoutParams(0,-2,1));
        qualityButton=button(UiText.text(R.string.balanced),false);qualityButton.setId(R.id.quality_picker);qualityButton.setContentDescription(UiText.text(R.string.video_quality));qualityButton.setTextSize(12);
        parameterHeading.addView(qualityButton,new LinearLayout.LayoutParams(dp(116),dp(34)));
        qualityButton.setOnClickListener(v -> choiceMenu(qualityButton,qualityNames(),currentQuality(),index -> {if(index<3)applyPreset(index);}));
        add(parameters,parameterHeading,34);gap(parameters,10);
        LinearLayout numbers = row(); LinearLayout a = column(), b = column(); equal(numbers, a, false); equal(numbers, b, true);
        size = field(a, UiText.text(R.string.max_edge_px), "" + profile.maxSize, true);
        bitrate = field(b, UiText.text(R.string.bit_rate_mbps), "" + profile.bitrate, true); add(parameters, numbers, -2); gap(parameters, 10);
        LinearLayout more = row(); LinearLayout c = column(), d = column(); equal(more, c, false); equal(more, d, true);
        fps = field(c, UiText.text(R.string.frame_limit_fps), "" + profile.fps, true);
        add(d, label(UiText.text(R.string.video_codec), 11, MUTED), -2); gap(d, 4);
        codec = new Spinner(this); codec.setContentDescription(UiText.text(R.string.video_codec));
        ArrayAdapter<String> codecs = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, new String[]{"H.264", "H.265"}) {
            @Override public View getView(int position,View convert,ViewGroup parent) {
                TextView value=label(getItem(position),16,TEXT);value.setSingleLine(true);value.setGravity(Gravity.CENTER_VERTICAL);
                value.setPadding(dp(4),0,0,0);return value;
            }
            @Override public View getDropDownView(int position,View convert,ViewGroup parent) {
                boolean selected=position==codec.getSelectedItemPosition();
                LinearLayout option=row();option.setPadding(dp(12),0,dp(12),0);
                option.setBackground(background(selected?0xff203e3d:CARD,10));
                option.setLayoutParams(new AbsListView.LayoutParams(-1,dp(48)));
                option.addView(label(getItem(position),15,selected?ACCENT:TEXT),new LinearLayout.LayoutParams(0,-2,1));
                ImageView mark=new ImageView(MainActivity.this);
                mark.setImageResource(selected?R.drawable.ic_check_circle:R.drawable.ic_circle_outline);
                mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(20),dp(20));mp.setMarginStart(dp(8));option.addView(mark,mp);
                return option;
            }
        };
        codec.setAdapter(codecs); codec.setSelection(profile.codec.equals("h265") ? 1 : 0);
        codec.setBackground(getDrawable(R.drawable.spinner_background)); codec.setPadding(dp(8), 0, dp(30), 0);
        codec.setPopupBackgroundDrawable(background(CARD, 12)); add(d, codec, 44);
        add(parameters, more, -2); gap(parameters, 8);
        add(parameters, label(UiText.text(R.string.max_edge_0_original_size_h_264_offers_better_compatibility), 10, MUTED), -2); gap(parameters, 4);
        showNavigation = new Switch(this); showNavigation.setText(UiText.text(R.string.show_navigation_keys)); showNavigation.setTextSize(14); showNavigation.setTextColor(TEXT); showNavigation.setChecked(profile.showNavigation); add(parameters, showNavigation, 40);
        viewOnly = new Switch(this); viewOnly.setText(UiText.text(R.string.view_only)); viewOnly.setTextSize(14); viewOnly.setTextColor(TEXT); viewOnly.setChecked(profile.viewOnly); add(parameters, viewOnly, 40);
        LinearLayout sound=row();
        forwardAudio=new Switch(this);forwardAudio.setText(UiText.text(R.string.play_remote_audio));forwardAudio.setTextSize(13);forwardAudio.setTextColor(TEXT);forwardAudio.setChecked(profile.forwardAudio);
        forwardMic=new Switch(this);forwardMic.setText(UiText.text(R.string.forward_local_microphone));forwardMic.setTextSize(13);forwardMic.setTextColor(TEXT);forwardMic.setChecked(profile.forwardMic);
        equal(sound,forwardAudio,false);equal(sound,forwardMic,true);add(parameters,sound,44);
        forwardMic.setEnabled(!profile.viewOnly);forwardMic.setAlpha(profile.viewOnly?.4f:1);
        viewOnly.setOnCheckedChangeListener((button,watching) -> {forwardMic.setEnabled(!watching);forwardMic.setAlpha(watching?.4f:1);});
        add(parameters,label(UiText.text(R.string.replaces_recording_input_on_the_remote_device_disabled_in_view_o),10,MUTED),-2);
        syncRotation=new Switch(this);syncRotation.setText(UiText.text(R.string.sync_remote_orientation));syncRotation.setTextSize(14);syncRotation.setTextColor(TEXT);syncRotation.setChecked(profile.syncRotation);add(parameters,syncRotation,40);
        stayAwake = new Switch(this); stayAwake.setText(UiText.text(R.string.keep_remote_awake_while_charging)); stayAwake.setTextSize(14); stayAwake.setTextColor(TEXT); stayAwake.setChecked(profile.stayAwake); add(parameters, stayAwake, 40);
        LinearLayout dock = column(); dock.setPadding(dp(16), dp(10), dp(16), dp(12));
        Button connect = button(UiText.text(R.string.connect), true); connect.setTextSize(17); add(dock, connect, 52); add(root, dock, -2);
        TextWatcher qualityWatcher=new TextWatcher(){
            public void beforeTextChanged(CharSequence t,int start,int count,int after){}
            public void onTextChanged(CharSequence t,int start,int before,int count){updateQuality();}
            public void afterTextChanged(Editable text){}
        };
        size.addTextChangedListener(qualityWatcher);bitrate.addTextChangedListener(qualityWatcher);fps.addTextChangedListener(qualityWatcher);
        codec.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(android.widget.AdapterView<?> parent,View view,int position,long id){updateQuality();}
            public void onNothingSelected(android.widget.AdapterView<?> parent){}
        });updateQuality();scroll.post(updateHint);
        connect.setOnClickListener(v -> {
            try { Profile p = readForm(); persist(p); connectProfile(p); }
            catch (Exception e) { toast(UiText.error(e)); }
        });
    }

    private void configIcon(Button button,int icon){android.graphics.drawable.Drawable image=getDrawable(icon);image.setBounds(0,0,dp(16),dp(16));button.setCompoundDrawablesRelative(image,null,null,null);button.setCompoundDrawablePadding(dp(4));}
    private void buildProxyFields(LinearLayout parent,ProxyConfig value){
        proxyPanel=column();proxyPanel.setId(R.id.proxy_panel);proxyPanel.setPadding(0,dp(10),0,0);add(parent,proxyPanel,-2);
        proxyEnabled=new Switch(this);proxyEnabled.setText(UiText.text(R.string.proxy_enabled));proxyEnabled.setTextColor(TEXT);proxyEnabled.setTextSize(13);proxyEnabled.setId(R.id.proxy_enabled);add(proxyPanel,proxyEnabled,40);
        proxyType=button("",false);proxyType.setId(R.id.proxy_type);add(proxyPanel,proxyType,40);
        LinearLayout route=row(),routeHost=column(),routePort=column();LinearLayout.LayoutParams rh=new LinearLayout.LayoutParams(0,-2,1);rh.rightMargin=dp(10);route.addView(routeHost,rh);route.addView(routePort,new LinearLayout.LayoutParams(dp(80),-2));add(proxyPanel,route,-2);
        proxyHost=field(routeHost,UiText.text(R.string.proxy_host),"",false);proxyHost.setId(R.id.proxy_host);
        proxyPort=field(routePort,UiText.text(R.string.proxy_port),"",true);proxyPort.setId(R.id.proxy_port);
        LinearLayout credentials=row(),userGroup=column(),passwordGroup=column();equal(credentials,userGroup,false);equal(credentials,passwordGroup,true);add(proxyPanel,credentials,-2);
        proxyUsername=field(userGroup,UiText.text(R.string.proxy_username),"",false);proxyUsername.setId(R.id.proxy_username);
        proxyPassword=field(passwordGroup,UiText.text(R.string.proxy_password),"",false);proxyPassword.setId(R.id.proxy_password);proxyPassword.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        applyProxyFields(value);proxyEnabled.setOnCheckedChangeListener((button,checked)->updateProxyUi());
        proxyType.setOnClickListener(v->{String[] types={"http","https","socks5"};choiceMenu(proxyType,new String[]{"HTTP CONNECT","HTTPS CONNECT","SOCKS5"},java.util.Arrays.asList(types).indexOf(proxyScheme),index->{
            String oldDefault=proxyScheme.equals("https")?"443":proxyScheme.equals("http")?"8080":"1080";proxyScheme=types[index];
            if(proxyPort.getText().toString().equals(oldDefault))proxyPort.setText(proxyScheme.equals("https")?"443":proxyScheme.equals("http")?"8080":"1080");updateProxyUi();
        });});updateProxyUi();
    }
    private void applyProxyFields(ProxyConfig p){proxyScheme=p.type;proxyEnabled.setChecked(p.enabled);proxyHost.setText(p.host);proxyPort.setText(String.valueOf(p.port));proxyUsername.setText(p.username);proxyPassword.setText(p.password);updateProxyUi();}
    private ProxyConfig readProxy(){ProxyConfig p=new ProxyConfig();p.enabled=proxyEnabled.isChecked();p.type=proxyScheme;p.host=proxyHost.getText().toString().trim();p.username=proxyUsername.getText().toString();p.password=proxyPassword.getText().toString();try{p.port=Integer.parseInt(proxyPort.getText().toString());}catch(NumberFormatException ignored){p.port=0;}return p;}
    private void updateProxyUi(){if(proxyPanel==null)return;proxyPanel.setVisibility(proxyExpanded?View.VISIBLE:View.GONE);proxyType.setText(proxyScheme.toUpperCase(java.util.Locale.ROOT)+"  ▾");proxyToggle.setColorFilter(proxyEnabled.isChecked()?ACCENT:MUTED);}
    private String[] qualityNames(){return new String[]{UiText.text(R.string.economy),UiText.text(R.string.balanced),UiText.text(R.string.high_quality),UiText.text(R.string.custom)};}
    private void updateTransportUi(){
        boolean usb=connectionType.equals("usb");
        transportPicker.setText(UiText.text(usb?R.string.usb_adb:R.string.network_adb)+"  ▾");
        pairButton.setVisibility(usb?View.GONE:View.VISIBLE);networkAddress.setVisibility(usb?View.GONE:View.VISIBLE);networkHint.setVisibility(usb?View.GONE:View.VISIBLE);proxyPanel.setVisibility(!usb&&proxyExpanded?View.VISIBLE:View.GONE);usbAddress.setVisibility(usb?View.VISIBLE:View.GONE);
        java.util.List<UsbDevice> devices=UsbAdb.devices(usbManager);
        if(selectedUsb!=null && devices.stream().noneMatch(d -> d.getDeviceName().equals(selectedUsb.getDeviceName())))selectedUsb=null;
        if(selectedUsb==null){
            java.util.List<UsbDevice> matching=new java.util.ArrayList<>();
            for(UsbDevice d:devices)if(d.getVendorId()==profile.usbVendor && d.getProductId()==profile.usbProduct
                    && (profile.usbSerial.isEmpty() || profile.usbSerial.equals(UsbAdb.serial(usbManager,d))))matching.add(d);
            if(matching.size()==1)selectedUsb=matching.get(0);
            else if(devices.size()==1)selectedUsb=devices.get(0);
        }
        usbPicker.setText((selectedUsb==null?UiText.text(R.string.choose_usb_device):UsbAdb.label(selectedUsb))+"  ▾");
        usbHint.setText(UiText.text(getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_USB_HOST)?R.string.usb_instructions:R.string.usb_host_unavailable));
    }
    private void chooseUsbDevice(){
        updateTransportUi();java.util.List<UsbDevice> devices=UsbAdb.devices(usbManager);
        if(devices.isEmpty()){toast(UiText.text(R.string.usb_no_devices));return;}
        String[] labels=new String[devices.size()];int selected=-1;
        for(int i=0;i<devices.size();i++){
            UsbDevice d=devices.get(i);String serial=UsbAdb.serial(usbManager,d);
            labels[i]=UsbAdb.label(d)+(serial.isEmpty()?(devices.size()>1?" · #"+(i+1):""):" · "+serial);
            if(selectedUsb!=null && d.getDeviceName().equals(selectedUsb.getDeviceName()))selected=i;
        }
        choiceMenu(usbPicker,labels,selected,index -> {cancelUsbPermission();selectedUsb=devices.get(index);updateTransportUi();});
    }
    private void usbAttachedIntent(Intent intent){
        if(mirroring || !UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction()))return;
        Object value=intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
        if(value instanceof UsbDevice && UsbAdb.adbInterface((UsbDevice)value)!=null){
            cancelUsbPermission();connectionType="usb";selectedUsb=(UsbDevice)value;updateTransportUi();
        }
    }
    private void handleUsbEvent(Intent intent){
        Object value=intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
        UsbDevice device=value instanceof UsbDevice?(UsbDevice)value:null;
        if((getPackageName()+".USB_PERMISSION").equals(intent.getAction())){
            if(pendingUsbProfile==null || usbPermissionUri==null || !usbPermissionUri.equals(intent.getData()))return;
            if(device!=null && device.getDeviceName().equals(pendingUsbProfile.usbDeviceName)
                    && intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED,false) && usbManager.hasPermission(device)){
                usbGranted=true;completeUsbPermission();
            }else{cancelUsbPermission();toast(UiText.text(R.string.usb_permission_denied));}
            return;
        }
        if(UsbManager.ACTION_USB_DEVICE_DETACHED.equals(intent.getAction()) && device!=null){
            if(pendingUsbProfile!=null && device.getDeviceName().equals(pendingUsbProfile.usbDeviceName))cancelUsbPermission();
            if(activeUsb!=null && device.getDeviceName().equals(activeUsb.getDeviceName()))disconnect(UiText.text(R.string.usb_disconnected));
        }
        if(!mirroring && usbPicker!=null)updateTransportUi();
    }
    private void completeUsbPermission(){
        if(!resumed || !usbGranted || pendingUsbProfile==null)return;
        Profile p=pendingUsbProfile;UsbDevice device=usbManager==null?null:usbManager.getDeviceList().get(p.usbDeviceName);cancelUsbPermission();
        if(device==null || !usbManager.hasPermission(device)){toast(UiText.text(R.string.usb_not_connected));return;}
        usbReady(p,device);
    }
    private void usbReady(Profile p,UsbDevice device){
        String serial=UsbAdb.serial(usbManager,device);
        if(!p.name.isEmpty() && profile.isUsb() && !profile.usbSerial.isEmpty() && !serial.isEmpty() && !serial.equals(profile.usbSerial))p.name="";
        p.usbSerial=serial;p.usbLabel=UsbAdb.label(device);p.usbVendor=device.getVendorId();p.usbProduct=device.getProductId();p.usbDeviceName=device.getDeviceName();
        selectedUsb=device;persist(p);showMirror(p);
    }
    private void cancelUsbPermission(){
        if(usbPermission!=null)usbPermission.cancel();usbPermission=null;usbPermissionUri=null;pendingUsbProfile=null;usbGranted=false;
    }
    private int currentQuality(){
        if(size==null || bitrate==null || fps==null || codec==null)return 3;
        int[] sizes={1024,1600,2400},bits={2,6,12},rates={30,60,60};
        for(int i=0;i<3;i++)if(size.getText().toString().equals(""+sizes[i]) && bitrate.getText().toString().equals(""+bits[i])
                && fps.getText().toString().equals(""+rates[i]) && codec.getSelectedItemPosition()==0)return i;
        return 3;
    }
    private void updateQuality(){if(qualityButton!=null)qualityButton.setText(qualityNames()[currentQuality()]+"  ▾");}
    private void choiceMenu(View anchor,String[] names,int selected,java.util.function.IntConsumer select){
        if(choicePopup!=null)choicePopup.dismiss();
        LinearLayout menu=column();menu.setPadding(dp(6),dp(6),dp(6),dp(6));menu.setBackground(background(CARD,14));
        android.widget.PopupWindow popup=new android.widget.PopupWindow(menu,Math.min(dp(260),getResources().getDisplayMetrics().widthPixels-dp(32)),-2,true);
        popup.setBackgroundDrawable(background(CARD,14));popup.setElevation(dp(14));popup.setOutsideTouchable(true);
        choicePopup=popup;popup.setOnDismissListener(() -> {if(choicePopup==popup)choicePopup=null;});
        for(int i=0;i<names.length;i++){
            final int index=i;boolean active=i==selected;
            LinearLayout option=row();option.setPadding(dp(12),0,dp(12),0);option.setBackground(background(active?0xff203e3d:CARD,10));
            option.setSelected(active);option.setContentDescription(names[i]);option.setFocusable(true);
            option.addView(label(names[i],14,active?ACCENT:TEXT),new LinearLayout.LayoutParams(0,-2,1));
            ImageView mark=new ImageView(this);mark.setImageResource(active?R.drawable.ic_check_circle:R.drawable.ic_circle_outline);
            mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);option.addView(mark,new LinearLayout.LayoutParams(dp(20),dp(20)));
            add(menu,option,46);option.setOnClickListener(v -> {popup.dismiss();select.accept(index);});
        }
        popup.showAsDropDown(anchor,0,dp(5),Gravity.END);
    }
    private LinearLayout settingsLink(int title,String url,int id){
        LinearLayout link=column();link.setId(id);link.setPadding(dp(14),dp(12),dp(14),dp(12));link.setBackground(background(BG,14));
        link.setContentDescription(UiText.text(title)+" · "+url);link.setFocusable(true);
        add(link,label(UiText.text(title)+"  ↗",14,ACCENT),-2);gap(link,4);
        TextView address=label(url,11,MUTED);address.setSingleLine(true);address.setEllipsize(android.text.TextUtils.TruncateAt.END);add(link,address,-2);
        link.setOnClickListener(v -> {
            try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
            catch(android.content.ActivityNotFoundException e){toast(UiText.text(R.string.no_browser_available));}
        });
        return link;
    }
    private void showAppSettings(){
        if(mirroring || appSettingsDialog!=null)return;
        LinearLayout body=configPanel(UiText.text(R.string.app_settings),UiText.text(R.string.app_settings_hint));
        EditText localName=field(body,UiText.text(R.string.local_device_name),AdbIdentity.localName(this),false);localName.setId(R.id.local_device_name);
        TextView namePreview=label("",11,MUTED);add(body,namePreview,-2);gap(body,12);
        Runnable saveName=() -> {
            try{String display=com.tananaev.adblib.AdbCrypto.deviceLabel(localName.getText().toString());namePreview.setText(UiText.format(R.string.pair_name_preview,display));namePreview.setTextColor(MUTED);prefs.edit().putString("localName",localName.getText().toString()).apply();}
            catch(java.io.IOException e){namePreview.setText(UiText.text(R.string.pair_name_invalid));namePreview.setTextColor(0xffffb6aa);}
        };
        localName.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){saveName.run();}public void afterTextChanged(Editable s){}});saveName.run();
        add(body,languageRow(),48);gap(body,12);
        Switch pip=new Switch(this);pip.setText(UiText.text(R.string.pip_on_leave));pip.setTextSize(14);pip.setTextColor(TEXT);
        pip.setChecked(pipOnLeave());pip.setId(R.id.pip_switch);
        pip.setOnCheckedChangeListener((button,on) -> prefs.edit().putBoolean("pipOnLeave",on).apply());
        add(body,pip,44);gap(body,8);
        Switch audio=new Switch(this);audio.setText(UiText.text(R.string.keepalive_audio));audio.setTextSize(14);audio.setTextColor(TEXT);
        audio.setChecked(audioKeepAliveEnabled());audio.setId(R.id.audio_keepalive_switch);
        audio.setOnCheckedChangeListener((button,on) -> prefs.edit().putBoolean("audioKeepAlive",on).apply());
        add(body,audio,44);gap(body,8);
        add(body,backgroundGraceRow(),48);gap(body,2);
        add(body,label(UiText.text(R.string.background_keepalive_hint),11,MUTED),-2);gap(body,20);
        TextView about=label(UiText.text(R.string.about),13,MUTED);about.setTypeface(null,Typeface.BOLD);add(body,about,-2);gap(body,12);
        LinearLayout identity=row();ImageView logo=new ImageView(this);logo.setImageResource(R.mipmap.ic_launcher);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);identity.addView(logo,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout name=column();TextView appName=label(UiText.text(R.string.app_name),17,TEXT);appName.setTypeface(null,Typeface.BOLD);
        add(name,appName,-2);gap(name,4);add(name,label(UiText.text(R.string.app_description),12,MUTED),-2);
        LinearLayout.LayoutParams nameParams=new LinearLayout.LayoutParams(0,-2,1);nameParams.setMarginStart(dp(12));identity.addView(name,nameParams);add(body,identity,-2);gap(body,16);
        TextView version=label(UiText.format(R.string.app_version,BuildConfig.VERSION_NAME,BuildConfig.VERSION_CODE),13,TEXT);version.setId(R.id.app_version);
        add(body,version,-2);gap(body,8);add(body,label(UiText.text(R.string.app_license),12,MUTED),-2);gap(body,18);
        add(body,settingsLink(R.string.project_homepage,"https://scrcpy.oh-my-term.cn/",R.id.homepage_link),-2);gap(body,12);
        add(body,settingsLink(R.string.code_repository,"https://github.com/moteng-network/scrcpy-apk",R.id.repository_link),-2);gap(body,12);
        add(body,settingsLink(R.string.privacy_policy,"https://scrcpy.oh-my-term.cn/privacy.html",R.id.privacy_link),-2);
        LinearLayout actions=row();Button done=button(UiText.text(R.string.done),true);done.setId(R.id.app_settings_done);configAction(actions,done,1,true);
        LinearLayout content=editorPanel(body,actions);ScrollView scroll=(ScrollView)content.getChildAt(0);
        scroll.setId(R.id.app_settings_scroll);scroll.setScrollbarFadingEnabled(false);scroll.setVerticalFadingEdgeEnabled(true);scroll.setFadingEdgeLength(dp(16));
        Dialog dialog=showConfigDialog(content,dp(440));appSettingsDialog=dialog;
        dialog.setOnDismissListener(ignored -> {if(appSettingsDialog==dialog)appSettingsDialog=null;});done.setOnClickListener(v -> {try{com.tananaev.adblib.AdbCrypto.deviceLabel(localName.getText().toString());dialog.dismiss();}catch(java.io.IOException e){toast(UiText.text(R.string.pair_name_invalid));}});
    }
    private LinearLayout languageRow(){
        LinearLayout language=row();language.addView(label(UiText.text(R.string.interface_language),14,TEXT),new LinearLayout.LayoutParams(0,-2,1));
        String[] options={"system","zh","en"};int selected=Math.max(0,java.util.Arrays.asList(options).indexOf(UiText.language()));
        Button picker=button(languageNames()[selected]+"  ▾",false);picker.setId(R.id.language_picker);picker.setTextSize(12);
        language.addView(picker,new LinearLayout.LayoutParams(-2,dp(40)));picker.setOnClickListener(v -> languagePicker(picker));return language;
    }
    private String[] languageNames(){return new String[]{UiText.text(R.string.follow_system),UiText.text(R.string.language_label),"English"};}
    private int[] backgroundGraceValues(){return new int[]{30,60,300,0};}
    private String[] backgroundGraceNames(){return new String[]{UiText.text(R.string.keepalive_30_seconds),UiText.text(R.string.keepalive_1_minute),UiText.text(R.string.keepalive_5_minutes),UiText.text(R.string.keepalive_never)};}
    private int backgroundGraceIndex(){int seconds=backgroundGraceSeconds();int[] values=backgroundGraceValues();for(int i=0;i<values.length;i++)if(values[i]==seconds)return i;return 1;}
    private LinearLayout backgroundGraceRow(){
        LinearLayout row=row();row.addView(label(UiText.text(R.string.background_keepalive),14,TEXT),new LinearLayout.LayoutParams(0,-2,1));
        Button picker=button(backgroundGraceNames()[backgroundGraceIndex()]+"  ▾",false);picker.setId(R.id.background_picker);picker.setTextSize(12);
        row.addView(picker,new LinearLayout.LayoutParams(-2,dp(40)));
        picker.setOnClickListener(v -> choiceMenu(picker,backgroundGraceNames(),backgroundGraceIndex(),index -> {
            prefs.edit().putInt("backgroundGraceSeconds",backgroundGraceValues()[index]).apply();
            picker.setText(backgroundGraceNames()[index]+"  ▾");
        }));
        return row;
    }
    private void languagePicker(View anchor){
        String[] options={"system","zh","en"};int selected=java.util.Arrays.asList(options).indexOf(UiText.language());
        choiceMenu(anchor,languageNames(),selected,index -> {
            prefs.edit().putString("language",options[index]).apply();UiText.setLanguage(options[index]);
            if(mirroring)refreshMirrorLanguage();else refreshFormLanguage();
        });
    }
    private void refreshFormLanguage(){
        boolean reopen=appSettingsDialog!=null && appSettingsDialog.isShowing();
        Dialog previous=appSettingsDialog;appSettingsDialog=null;if(previous!=null)previous.dismiss();
        String method=connectionType;UsbDevice selection=selectedUsb;ProxyConfig proxy=readProxy();String proxyRawPort=proxyPort.getText().toString();boolean expanded=proxyExpanded;
        String[] values={host.getText().toString(),port.getText().toString(),size.getText().toString(),bitrate.getText().toString(),fps.getText().toString()};
        boolean[] flags={showNavigation.isChecked(),viewOnly.isChecked(),forwardAudio.isChecked(),forwardMic.isChecked(),syncRotation.isChecked(),stayAwake.isChecked()};
        int encoding=codec.getSelectedItemPosition(),scrollY=formScroll.getScrollY();
        showForm();EditText[] fields={host,port,size,bitrate,fps};for(int i=0;i<fields.length;i++)fields[i].setText(values[i]);
        showNavigation.setChecked(flags[0]);viewOnly.setChecked(flags[1]);forwardAudio.setChecked(flags[2]);forwardMic.setChecked(flags[3]);syncRotation.setChecked(flags[4]);stayAwake.setChecked(flags[5]);codec.setSelection(encoding);
        applyProxyFields(proxy);proxyPort.setText(proxyRawPort);proxyExpanded=expanded;updateProxyUi();
        connectionType=method;selectedUsb=selection;updateTransportUi();
        formScroll.post(() -> formScroll.scrollTo(0,scrollY));updateQuality();if(reopen)showAppSettings();
    }
    private void refreshMirrorLanguage(){
        surface.setContentDescription(UiText.text(R.string.remote_screen));remoteInput.setContentDescription(UiText.text(R.string.remote_touch_area));
        statusRail.setContentDescription(UiText.text(R.string.landscape_connection_status));controlRail.setContentDescription(UiText.text(R.string.landscape_controls));
        navigationKeys.get(2).setContentDescription(UiText.text(R.string.recent_apps));keyboardToggle.setContentDescription(UiText.text(R.string.virtual_keyboard));actionKeys.get(1).setContentDescription(UiText.text(R.string.remote_settings));
        navigationKeys.get(2).setTooltipText(navigationKeys.get(2).getContentDescription());
        keyboardToggle.setTooltipText(keyboardToggle.getContentDescription());actionKeys.get(1).setTooltipText(actionKeys.get(1).getContentDescription());
        remoteKeyboard.refreshLabels();refreshQuickPanelTexts();
        updateConnectionStatus(connectedDevice==null?UiText.text(R.string.connecting):"● "+(profile.viewOnly?UiText.text(R.string.view_only):UiText.text(R.string.connected))+"\n"+connectedDevice);
        if(settingsDialog!=null && settingsDialog.isShowing()){
            Dialog previous=settingsDialog;settingsDialog=null;previous.dismiss();showRuntimeSettings();
        }
    }
    private void showRuntimeSettings(){
        if(!mirroring || settingsDialog!=null)return;
        remoteInput.cancel();LinearLayout body=configPanel(UiText.text(R.string.remote_settings),UiText.text(R.string.changes_take_effect_immediately_and_are_remembered_for_this_conn));
        LinearLayout rotations=row();
        Button left=button(UiText.text(R.string.rotate_left),false),right=button(UiText.text(R.string.rotate_right),false);
        left.setId(R.id.rotate_left);right.setId(R.id.rotate_right);
        equal(rotations,left,false);equal(rotations,right,true);add(body,rotations,42);gap(body,8);
        for(Button rotation:new Button[]{left,right}){rotation.setHeight(dp(42));rotation.setEnabled(!profile.viewOnly);rotation.setAlpha(profile.viewOnly?.4f:1);}
        left.setOnClickListener(v -> {if(session!=null)session.rotate(false);});
        right.setOnClickListener(v -> {if(session!=null)session.rotate(true);});
        add(body,label(UiText.text(R.string.manual_rotation_hint),11,MUTED),-2);gap(body,10);
        runtimeSwitches.clear();
        runtimeSwitch(body,"showNavigation",UiText.text(R.string.show_navigation_keys),true);
        runtimeSwitch(body,"forwardAudio",UiText.text(R.string.play_remote_audio),true);
        runtimeSwitch(body,"forwardMic",UiText.text(R.string.forward_local_microphone),!profile.viewOnly);
        runtimeSwitch(body,"stayAwake",UiText.text(R.string.keep_remote_awake_while_charging),true);
        runtimeSwitch(body,"syncRotation",UiText.text(R.string.sync_remote_orientation),!profile.viewOnly);
        add(body,label(UiText.text(R.string.turning_off_orientation_sync_or_keep_awake_restores_the_remote_d),11,MUTED),-2);gap(body,6);
        runtimeSwitch(body,"keyboard",UiText.text(R.string.show_virtual_keyboard),!profile.viewOnly);
        add(body,languageRow(),48);gap(body,8);
        add(body,label(profile.viewOnly?UiText.text(R.string.view_only_mode_does_not_send_keys_microphone_input_or_orientatio):UiText.text(R.string.disconnect_to_change_the_address_video_quality_or_view_only_mode),11,MUTED),-2);
        LinearLayout actions=row();Button disconnect=button(UiText.text(R.string.disconnect),false),done=button(UiText.text(R.string.done),true);
        disconnect.setTextColor(0xffffb6aa);disconnect.setBackground(background(0xff352a31,14));
        disconnect.setId(R.id.runtime_disconnect);done.setId(R.id.runtime_done);
        configAction(actions,disconnect,1.2f,false);configAction(actions,done,1,true);
        LinearLayout content=editorPanel(body,actions);content.setBackground(background(0xc817232d,22));
        ScrollView settingScroll=(ScrollView)content.getChildAt(0);
        settingScroll.setId(R.id.runtime_scroll);settingScroll.setScrollbarFadingEnabled(false);settingScroll.setVerticalFadingEdgeEnabled(true);settingScroll.setFadingEdgeLength(dp(16));
        Dialog dialog=showConfigDialog(content,dp(610));settingsDialog=dialog;
        WindowManager.LayoutParams window=dialog.getWindow().getAttributes();window.dimAmount=.08f;dialog.getWindow().setAttributes(window);
        dialog.setOnDismissListener(ignored -> {if(settingsDialog==dialog){settingsDialog=null;runtimeSwitches.clear();}});
        disconnect.setOnClickListener(v -> confirmDisconnect());done.setOnClickListener(v -> dialog.dismiss());updateRuntimeSwitches();
    }
    private void runtimeSwitch(LinearLayout parent,String key,String title,boolean enabled){
        Switch toggle=new Switch(this);toggle.setText(title);toggle.setTextSize(14);toggle.setTextColor(TEXT);toggle.setEnabled(enabled);toggle.setAlpha(enabled?1:.4f);
        int id=getResources().getIdentifier("option_"+key,"id",getPackageName());if(id!=0)toggle.setId(id);
        add(parent,toggle,44);runtimeSwitches.put(key,toggle);
        toggle.setOnCheckedChangeListener((button,checked) -> {
            if(updatingRuntime)return;
            if(key.equals("forwardMic") && checked && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
                updateRuntimeSwitches();permissionForRuntimeMic=true;permissionGeneration=generation;
                requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},41);return;
            }
            applyRuntime(key,checked);
        });
    }
    private void applyRuntime(String key,boolean value){
        if(!mirroring || session==null)return;
        switch(key){
            case "showNavigation":profile.showNavigation=value;refreshNavigation();break;
            case "forwardAudio":profile.forwardAudio=value;session.playback(value);break;
            case "forwardMic":profile.forwardMic=value;session.microphone(value);break;
            case "stayAwake":profile.stayAwake=value;session.stayAwake(value);break;
            case "syncRotation":profile.syncRotation=value;session.syncRotation(value);syncOrientation();break;
            case "keyboard":showKeyboard(value);break;
            default:return;
        }
        persistRuntime();updateRuntimeSwitches();
    }
    private void updateRuntimeSwitches(){
        updatingRuntime=true;
        try{
            for(java.util.Map.Entry<String,Switch> entry:runtimeSwitches.entrySet()){
                boolean value=false;
                switch(entry.getKey()){
                    case "showNavigation":value=profile.showNavigation;break;
                    case "forwardAudio":value=profile.forwardAudio;break;
                    case "forwardMic":value=profile.forwardMic;break;
                    case "stayAwake":value=profile.stayAwake;break;
                    case "syncRotation":value=profile.syncRotation;break;
                    case "keyboard":value=keyboardVisible;break;
                }
                entry.getValue().setChecked(value);
            }
        }finally{updatingRuntime=false;}
    }
    private void refreshNavigation(){
        remoteInput.cancel();for(View key:navigationKeys)detach(key);
        if(profile.showNavigation)for(int i=0;i<navigationKeys.size();i++){
            View key=navigationKeys.get(i);
            if(landscapeLayout)controlRail.addView(key,i);
            else {LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(48),dp(44));if(i<2)lp.setMarginEnd(dp(4));navigation.addView(key,lp);}
        }
        controlRail.requestLayout();navigation.requestLayout();dock.requestLayout();
    }
    private void persistRuntime(){
        persist(profile);if(profile.name.isEmpty())return;
        try{
            JSONArray saved=savedProfiles();JSONObject current=profile.json();
            for(int i=0;i<saved.length();i++){
                JSONObject item=saved.getJSONObject(i);
                if(item.optString("name").equals(profile.name) && Profile.from(item).sameEndpoint(profile)){
                    for(String key:new String[]{"showNavigation","forwardAudio","forwardMic","stayAwake","syncRotation"})item.put(key,current.get(key));
                }
            }
            prefs.edit().putString("profiles",saved.toString()).apply();
        }catch(Exception e){toast(UiText.text(R.string.could_not_save_session_settings));}
    }

    private Profile readForm() {
        Profile p = new Profile(); p.name = profile.name; p.host = host.getText().toString().trim();
        p.transport=connectionType;p.proxy=readProxy();
        if(p.isUsb() && selectedUsb!=null){
            p.usbDeviceName=selectedUsb.getDeviceName();p.usbLabel=UsbAdb.label(selectedUsb);p.usbVendor=selectedUsb.getVendorId();p.usbProduct=selectedUsb.getProductId();p.usbSerial=UsbAdb.serial(usbManager,selectedUsb);
        }
        try {
            p.port = p.isUsb()?profile.port:Integer.parseInt(port.getText().toString()); p.maxSize = Integer.parseInt(size.getText().toString());
            p.bitrate = Integer.parseInt(bitrate.getText().toString()); p.fps = Integer.parseInt(fps.getText().toString());
        } catch (NumberFormatException e) { throw new IllegalArgumentException(UiText.text(R.string.enter_valid_numbers_in_all_numeric_fields)); }
        if (!p.sameEndpoint(profile)) p.name = "";
        p.codec = codec.getSelectedItemPosition() == 1 ? "h265" : "h264";
        p.showNavigation = showNavigation.isChecked(); p.viewOnly = viewOnly.isChecked(); p.stayAwake = stayAwake.isChecked();p.forwardAudio=forwardAudio.isChecked();p.forwardMic=forwardMic.isChecked();p.syncRotation=syncRotation.isChecked(); p.validate(); return p;
    }
    private void connectProfile(Profile p) {
        UsbDevice device=p.isUsb() && usbManager!=null?usbManager.getDeviceList().get(p.usbDeviceName):null;
        if(p.isUsb() && (device==null || UsbAdb.adbInterface(device)==null)){toast(UiText.text(R.string.usb_not_connected));return;}
        if(p.forwardMic && !p.viewOnly && checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED) {
            permissionProfile=p;requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},41);return;
        }
        if(!p.isUsb()){showMirror(p);return;}
        if(usbManager.hasPermission(device)){usbReady(p,device);return;}
        cancelUsbPermission();pendingUsbProfile=p;usbGranted=false;
        usbPermissionUri=Uri.parse("scrcpy-usb://permission/"+java.util.UUID.randomUUID());
        Intent grant=new Intent(getPackageName()+".USB_PERMISSION").setPackage(getPackageName()).setData(usbPermissionUri);
        usbPermission=PendingIntent.getBroadcast(this,0,grant,Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0);
        try{usbManager.requestPermission(device,usbPermission);}catch(RuntimeException e){cancelUsbPermission();toast(UiText.text(R.string.usb_permission_denied));}
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(request,permissions,results);
        if(request!=41)return;
        if(permissionForRuntimeMic) {
            permissionForRuntimeMic=false;
            if(mirroring && permissionGeneration==generation && session!=null) {
                if(results.length>0 && results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)applyRuntime("forwardMic",true);
                else toast(UiText.text(R.string.microphone_permission_denied_microphone_stays_off));
                updateRuntimeSwitches();
            }
            return;
        }
        Profile pending=permissionProfile;permissionProfile=null;
        if(pending!=null && results.length>0 && results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)connectProfile(pending);
        else toast(UiText.text(R.string.microphone_permission_is_required_you_can_turn_off_microphone_fo));
    }
    private void persist(Profile p) {
        try { prefs.edit().putString("last", p.json().toString()).apply(); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
    private void applyPreset(int i) {
        int[] sizes = {1024, 1600, 2400}, bits = {2, 6, 12}, rates = {30, 60, 60};
        size.setText("" + sizes[i]); bitrate.setText("" + bits[i]); fps.setText("" + rates[i]); codec.setSelection(0);
        updateQuality();toast(UiText.text(R.string.applied) + new String[]{UiText.text(R.string.economy), UiText.text(R.string.balanced), UiText.text(R.string.high_quality)}[i] + UiText.text(R.string.quality_you_can_adjust_the_values));
    }
    private JSONArray savedProfiles() {
        try { return new JSONArray(prefs.getString("profiles", "[]")); }
        catch (Exception e) { return new JSONArray(); }
    }
    private void saveProfile() {
        final Profile p;
        try { p=readForm(); } catch(Exception e) { toast(UiText.error(e));return; }
        LinearLayout body=configPanel(UiText.text(R.string.save_connection_profile),UiText.text(R.string.saves_the_address_video_and_control_settings_saving_the_same_nam));
        EditText name=field(body,UiText.text(R.string.profile_name),p.name.isEmpty()?p.endpoint():p.name,false);
        name.setInputType(InputType.TYPE_CLASS_TEXT);name.setSingleLine(true);
        name.setImeOptions(EditorInfo.IME_ACTION_DONE|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        name.setHint(UiText.text(R.string.e_g_work_phone));name.setHintTextColor(MUTED);
        TextView error=inputError(body,name);
        LinearLayout actions=row();Button cancel=button(UiText.text(R.string.cancel),false),save=button(UiText.text(R.string.save),true);
        configAction(actions,cancel,1,false);configAction(actions,save,1.4f,true);
        Dialog dialog=showConfigDialog(editorPanel(body,actions),dp(260));
        cancel.setOnClickListener(v -> dismissEditorDialog(dialog));
        save.setOnClickListener(v -> {
            String n=name.getText().toString().trim();
            if(n.isEmpty()){showInputError(error,UiText.text(R.string.enter_a_profile_name));return;}
            p.name=n;
            try {
                JSONArray old=savedProfiles(),result=new JSONArray();
                for(int i=0;i<old.length();i++)if(!old.getJSONObject(i).optString("name").equals(n))result.put(old.getJSONObject(i));
                result.put(p.json());prefs.edit().putString("profiles",result.toString()).apply();persist(p);
                dismissEditorDialog(dialog);showForm();toast(UiText.format(R.string.saved_named,n));
            } catch(Exception e){showInputError(error,UiText.text(R.string.could_not_save)+e.getMessage());}
        });
    }
    private LinearLayout editorPanel(LinearLayout body, LinearLayout actions) {
        LinearLayout panel=column();panel.setBackground(background(CARD,22));panel.setClipToOutline(true);
        body.setBackground(null);body.setPadding(dp(20),dp(20),dp(20),dp(16));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);
        scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        actions.setPadding(dp(20),0,dp(20),dp(20));add(panel,actions,-2);return panel;
    }
    private TextView inputError(LinearLayout body, EditText editor) {
        TextView error=label("",12,0xffffb6aa);error.setPadding(0,dp(8),0,0);error.setVisibility(View.GONE);add(body,error,-2);
        editor.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) { }
            @Override public void onTextChanged(CharSequence s,int start,int before,int count) { error.setVisibility(View.GONE); }
            @Override public void afterTextChanged(Editable s) { }
        });return error;
    }
    private void showInputError(TextView error, String message) {
        error.setText(message);error.setVisibility(View.VISIBLE);
        error.post(() -> error.requestRectangleOnScreen(new Rect(0,0,error.getWidth(),error.getHeight()),true));
    }
    private void dismissEditorDialog(Dialog dialog) {
        if(dialog==null)return;
        View decor=dialog.getWindow().getDecorView();
        if(decor.getWindowToken()!=null)((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(decor.getWindowToken(),0);
        dialog.dismiss();
    }
    private LinearLayout configPanel(String title, String description) {
        LinearLayout panel = column(); panel.setPadding(dp(20), dp(20), dp(20), dp(20));
        panel.setBackground(background(CARD, 22));
        TextView heading = label(title, 20, TEXT); heading.setTypeface(null, Typeface.BOLD); add(panel, heading, -2);
        gap(panel, 8); add(panel, label(description, 12, MUTED), -2); gap(panel, 16);
        return panel;
    }
    private final class DialogFrame extends FrameLayout {
        DialogFrame(LinearLayout panel) {
            super(MainActivity.this);addView(panel,new FrameLayout.LayoutParams(-1,-1));
        }
        @Override protected void onMeasure(int widthSpec,int heightSpec) {
            int desired=(Integer)getChildAt(0).getTag();
            if(desired>=0) {
                int available=MeasureSpec.getMode(heightSpec)==MeasureSpec.UNSPECIFIED?desired:MeasureSpec.getSize(heightSpec);
                heightSpec=MeasureSpec.makeMeasureSpec(Math.min(desired,available),MeasureSpec.EXACTLY);
            }
            super.onMeasure(widthSpec,heightSpec);
        }
    }
    private Dialog showConfigDialog(LinearLayout panel, int height) {
        Dialog dialog = new Dialog(this); dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        panel.setTag(height);
        dialog.setOwnerActivity(this); dialog.setContentView(new DialogFrame(panel)); dialog.setCanceledOnTouchOutside(true);
        Window window = dialog.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        WindowManager.LayoutParams attrs = window.getAttributes(); attrs.dimAmount = .68f; window.setAttributes(attrs);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        window.getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            if(dialog.isShowing())resizeConfigDialog(dialog);
        });
        dialog.show(); resizeConfigDialog(dialog); return dialog;
    }
    private void resizeConfigDialog(Dialog dialog) {
        int width=Math.min(dp(440),getResources().getDisplayMetrics().widthPixels-dp(32));
        Window window=dialog.getWindow();WindowManager.LayoutParams attrs=window.getAttributes();
        // WRAP_CONTENT lets Android supply the IME's available frame to the bounded content.
        if(attrs.width!=width || attrs.height!=-2)window.setLayout(width,-2);
    }
    private void configAction(LinearLayout row, Button button, float weight, boolean last) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,dp(44),weight);
        if (!last) lp.setMarginEnd(dp(8)); row.addView(button,lp);
    }
    private boolean isCurrentConfig(Profile p) {
        return !p.name.isEmpty() && p.name.equals(profile.name) && p.sameEndpoint(profile);
    }
    private void loadProfiles() {
        JSONArray saved = savedProfiles();
        LinearLayout panel = configPanel(UiText.text(R.string.switch_connection_profile), UiText.text(R.string.select_a_device_and_confirm_to_switch_all_connection_settings));
        ScrollView scroll = new ScrollView(this); scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list = column(); scroll.addView(list,new ScrollView.LayoutParams(-1,-2));
        panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1)); gap(panel,16);
        LinearLayout actions = row();
        Button cancel = button(UiText.text(R.string.cancel),false), delete = button(UiText.text(R.string.delete),false), use = button(UiText.text(R.string.use_profile),true);
        delete.setTextColor(0xffffb6aa); delete.setBackground(background(0xff352a31,14));
        configAction(actions,cancel,1,false); configAction(actions,delete,1,false); configAction(actions,use,1.4f,true);
        add(panel,actions,-2);
        Dialog picker = showConfigDialog(panel,dp(168)+Math.max(dp(96),saved.length()*dp(76)));
        final int[] selected = {-1};
        for (int i=0;i<saved.length();i++) if (isCurrentConfig(Profile.from(saved.optJSONObject(i)))) selected[0]=i;
        java.util.ArrayList<LinearLayout> rows = new java.util.ArrayList<>();
        java.util.ArrayList<ImageView> marks = new java.util.ArrayList<>();
        Runnable selection = () -> {
            for (int i=0;i<rows.size();i++) {
                boolean active = i==selected[0];
                GradientDrawable bg = background(active ? 0xff203e3d : 0xff101c25,14);
                bg.setStroke(dp(1),active ? ACCENT : 0xff2b3c47);
                rows.get(i).setBackground(bg); rows.get(i).setSelected(active);
                marks.get(i).setImageResource(active ? R.drawable.ic_check_circle : R.drawable.ic_circle_outline);
            }
            boolean enabled = selected[0]>=0;
            use.setEnabled(enabled); use.setAlpha(enabled ? 1 : .35f);
            delete.setEnabled(enabled); delete.setAlpha(enabled ? 1 : .35f);
        };
        Runnable rebuild = () -> {
            list.removeAllViews(); rows.clear(); marks.clear();
            if (saved.length()==0) {
                TextView empty = label(UiText.text(R.string.no_saved_profiles_yet_enter_a_device_address_then_tap_save_profi),13,MUTED);
                empty.setGravity(Gravity.CENTER); empty.setPadding(dp(8),dp(16),dp(8),dp(16)); add(list,empty,-2);
            }
            for (int i=0;i<saved.length();i++) {
                final int index=i; Profile p=Profile.from(saved.optJSONObject(i));
                LinearLayout entry=row(); entry.setPadding(dp(12),dp(12),dp(12),dp(12));
                entry.setContentDescription(p.name+"\n"+p.endpoint()); entry.setFocusable(true); entry.setClickable(true);
                ImageView mark=new ImageView(this); mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(22),dp(22));mp.setMarginEnd(dp(12));entry.addView(mark,mp);
                LinearLayout details=column();
                TextView name=label(p.name.isEmpty()?p.endpoint():p.name,15,TEXT);name.setTypeface(null,Typeface.BOLD);
                name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);add(details,name,-2);gap(details,3);
                TextView address=label(p.endpoint(),12,MUTED);address.setSingleLine(true);
                address.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);add(details,address,-2);
                entry.addView(details,new LinearLayout.LayoutParams(0,-2,1));
                if (isCurrentConfig(p)) {
                    TextView badge=label(UiText.text(R.string.current),10,ACCENT);badge.setPadding(dp(6),dp(4),dp(6),dp(4));
                    badge.setBackground(background(0xff25453f,6));badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);bp.setMarginStart(dp(8));entry.addView(badge,bp);
                }
                entry.setOnClickListener(v -> {selected[0]=index;selection.run();});
                rows.add(entry); marks.add(mark);add(list,entry,-2);if(i<saved.length()-1)gap(list,8);
            }
            selection.run(); panel.setTag(dp(168)+Math.max(dp(96),saved.length()*dp(76))); resizeConfigDialog(picker);
        };
        cancel.setOnClickListener(v -> picker.dismiss());
        use.setOnClickListener(v -> {
            if (selected[0]<0) return;
            persist(Profile.from(saved.optJSONObject(selected[0]))); picker.dismiss(); showForm();
        });
        delete.setOnClickListener(v -> {
            if (selected[0]<0) return;
            final int index=selected[0]; Profile p=Profile.from(saved.optJSONObject(index));
            LinearLayout confirmPanel=configPanel(UiText.format(R.string.delete_named_title,p.name),p.endpoint()+UiText.text(R.string.this_removes_the_saved_connection_settings_for_this_device));
            LinearLayout confirmActions=row();Button keep=button(UiText.text(R.string.cancel),false), remove=button(UiText.text(R.string.delete_profile),false);
            remove.setTextColor(BG);remove.setBackground(background(0xffef9292,14));
            configAction(confirmActions,keep,1,false);configAction(confirmActions,remove,1.4f,true);add(confirmPanel,confirmActions,-2);
            Dialog confirm=showConfigDialog(confirmPanel,-2);
            keep.setOnClickListener(w -> confirm.dismiss());
            remove.setOnClickListener(w -> {
                saved.remove(index);prefs.edit().putString("profiles",saved.toString()).apply();
                if (isCurrentConfig(p)) {
                    profile.name="";configLabel.setText(UiText.text(R.string.connection_profile));
                    Profile last=lastProfile();
                    if(last.name.equals(p.name) && last.sameEndpoint(p)){last.name="";persist(last);}
                }
                selected[0]=-1;confirm.dismiss();rebuild.run();toast(UiText.text(R.string.profile_deleted));
            });
        });
        rebuild.run();
        panel.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if ((r-l!=or-ol || b-t!=ob-ot) && selected[0]>=0 && selected[0]<rows.size()) {
                View chosen=rows.get(selected[0]);
                chosen.requestRectangleOnScreen(new Rect(0,0,chosen.getWidth(),chosen.getHeight()),true);
            }
        });
    }

    private void showMirror(Profile p) {
        activeUsb=p.isUsb()?selectedUsb:null;final UsbDevice usb=activeUsb;
        profile = p;connectedDevice=null; keyboardVisible = false; mirroring = true; final int token = ++generation; videoWidth = videoHeight = 0;
        updateSystemBack();
        View focus = getCurrentFocus();
        if (focus != null) ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(focus.getWindowToken(), 0);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        hidePanHint();hideDisplayTooltip();
        FrameLayout root = new FrameLayout(this); mirrorRoot=root;root.setBackgroundColor(BG);setContentView(root);
        safeLeft=safeRight=safeBottom=0;safeTop=statusBarHeight();landscapeLayout=false;
        navigationKeys.clear();actionKeys.clear();
        mirrorBody = row(); root.addView(mirrorBody,new FrameLayout.LayoutParams(-1,-1));
        videoArea = new FrameLayout(this); videoArea.setBackgroundColor(Color.BLACK);
        mirrorBody.addView(videoArea,new LinearLayout.LayoutParams(-1,0,1));
        // TextureView, unlike SurfaceView, is clipped and transformed by the
        // view hierarchy, which is required for zoom and pan.
        surface = new TextureView(this); surface.setContentDescription(UiText.text(R.string.remote_screen));
        surface.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture texture,int width,int height) {
                if (token != generation || session != null) return;
                videoSurface=new Surface(texture);
                openSession(token,p,usb,videoSurface);
            }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture,int width,int height) { }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
                if (token == generation && session != null) disconnect(UiText.text(R.string.screen_closed_please_reconnect));
                Surface released=videoSurface;videoSurface=null;if(released!=null)released.release();
                return true;
            }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) { }
        });
        videoArea.addView(surface,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        remoteInput = new RemoteInputView(this,new RemoteInputView.Listener() {
            @Override public void touch(int action,long id,int x,int y,int w,int h,float pressure) {
                if (session!=null) session.touch(action,id,x,y,w,h,pressure);
            }
            @Override public void navigate(EdgeGesture.Edge edge) {
                if (session==null || p.viewOnly) return;
                if (edge==EdgeGesture.Edge.TOP) session.expandSettings();
                else if (edge==EdgeGesture.Edge.BOTTOM) session.key(3);
                else session.key(4);
            }
            @Override public void pan(float dx,float dy) { panBy(dx,dy); }
        });
        videoArea.addView(remoteInput,new FrameLayout.LayoutParams(-1,-1));
        zoomSlider=new ZoomSlider(this,value -> setZoom(progressZoom(value)));
        zoomSlider.setVisibility(View.GONE);
        zoomSlider.setContentDescription(UiText.text(R.string.zoom_slider));
        videoArea.addView(zoomSlider,new FrameLayout.LayoutParams(dp(56),dp(200)));
        remoteKeyboard = new RemoteKeyboard(this,new RemoteKeyboard.Listener() {
            @Override public void key(int code,int meta) { if(session!=null && !p.viewOnly)session.key(code,meta); }
            @Override public void text() { inputText(); }
            @Override public void paste() { pasteClipboard(); }
            @Override public void close() { showKeyboard(false); }
        });
        remoteKeyboard.setVisibility(View.GONE);mirrorBody.addView(remoteKeyboard);
        remoteKeyboard.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->updateTrayViewport());
        dock = new FrameLayout(this); dock.setPadding(dp(8),0,dp(8),0);
        root.addView(dock,new FrameLayout.LayoutParams(-1,dp(48),Gravity.BOTTOM));
        statusRail=new SafeRail(this,false,true);controlRail=new SafeRail(this,true,false);
        root.addView(statusRail);root.addView(controlRail);
        statusRail.setVisibility(View.GONE);controlRail.setVisibility(View.GONE);
        connectionStatus=label(UiText.text(R.string.connecting),9,ACCENT);connectionStatus.setSingleLine(false);connectionStatus.setMaxLines(3);
        connectionStatus.setIncludeFontPadding(false);connectionStatus.setLineSpacing(0,1.05f);
        connectionStatus.setAutoSizeTextTypeUniformWithConfiguration(8,10,1,TypedValue.COMPLEX_UNIT_SP);
        connectionStatus.setEllipsize(android.text.TextUtils.TruncateAt.END);
        connectionStatus.setGravity(Gravity.CENTER_VERTICAL);
        dock.addView(connectionStatus,new FrameLayout.LayoutParams(dp(90),-1,Gravity.START|Gravity.CENTER_VERTICAL));
        navigation=row();navigation.setGravity(Gravity.CENTER);
        {
            int[] icons={R.drawable.ic_back,R.drawable.ic_home,R.drawable.ic_recents}, codes={4,3,187};
            String[] names={"Back","Home",UiText.text(R.string.recent_apps)};
            for(int i=0;i<icons.length;i++) {
                final int code=codes[i];ImageButton key=iconButton(icons[i],names[i]);
                key.setEnabled(!p.viewOnly);key.setAlpha(p.viewOnly?.35f:1);
                key.setOnClickListener(v -> {if(session!=null)session.key(code);});
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(48),dp(44));
                if(i<2)lp.setMarginEnd(dp(4));if(p.showNavigation)navigation.addView(key,lp);navigationKeys.add(key);
            }
        }
        dock.addView(navigation,new FrameLayout.LayoutParams(-2,-1,Gravity.CENTER));
        LinearLayout actions=row();mirrorActions=actions;
        keyboardToggle=iconButton(R.drawable.ic_keyboard,UiText.text(R.string.virtual_keyboard));keyboardToggle.setEnabled(!p.viewOnly);
        keyboardToggle.setAlpha(p.viewOnly?.35f:1);keyboardToggle.setOnClickListener(v -> showKeyboard(!keyboardVisible));
        LinearLayout.LayoutParams keyboardParams=new LinearLayout.LayoutParams(dp(44),dp(44));keyboardParams.setMarginEnd(dp(4));
        actions.addView(keyboardToggle,keyboardParams);actionKeys.add(keyboardToggle);
        ImageButton exit=iconButton(R.drawable.ic_settings,UiText.text(R.string.remote_settings));exit.setId(R.id.runtime_settings);
        actions.addView(exit,new LinearLayout.LayoutParams(dp(44),dp(44)));actionKeys.add(exit);
        exit.setOnClickListener(v -> showRuntimeSettings());
        dock.addView(actions,new FrameLayout.LayoutParams(-2,-1,Gravity.END|Gravity.CENTER_VERTICAL));
        Runnable updateDock=() -> {
            if(landscapeLayout)return;
            int dockWidth=dock.getWidth(),navWidth=navigation.getMeasuredWidth();
            float start=(dockWidth-navWidth)/2f;
            // Compensate asymmetric cutouts so the three keys stay on the window's centerline.
            float shift=(safeRight-safeLeft)/2f;
            shift=Math.max(dock.getPaddingLeft()-start,Math.min(shift,dockWidth-dock.getPaddingRight()-start-navWidth));
            navigation.setTranslationX(shift);
            int leftSpace=Math.max(0,Math.round(start+shift)-dock.getPaddingLeft()-dp(8));
            int rightSpace=Math.max(0,Math.round(dockWidth-dock.getPaddingRight()-start-shift-navWidth)-dp(8));
            FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)connectionStatus.getLayoutParams();
            if(lp.width!=leftSpace){lp.width=leftSpace;connectionStatus.setLayoutParams(lp);}
            int actionWidth=Math.min(dp(44),Math.max(dp(24),(rightSpace-dp(4))/2));
            for(int i=0;i<actions.getChildCount();i++) {
                LinearLayout.LayoutParams ap=(LinearLayout.LayoutParams)actions.getChildAt(i).getLayoutParams();
                if(ap.width!=actionWidth){ap.width=actionWidth;actions.getChildAt(i).setLayoutParams(ap);}
            }
        };
        // Changing sibling widths during layout can discard their next measure.
        // Reflow after this pass when keys are attached or detached at runtime.
        dock.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> dock.post(updateDock));
        navigation.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> dock.post(updateDock));
        videoArea.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> fitVideo());
        surface.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> updateInputFrame());
        remoteInput.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> excludeLocalBackGestures());
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int left = 0, right = 0, top = statusBarHeight(), bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets mandatory = insets.getInsetsIgnoringVisibility(WindowInsets.Type.mandatorySystemGestures());
                android.graphics.Insets navInsets = insets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars());
                android.graphics.Insets gestures = insets.getInsetsIgnoringVisibility(WindowInsets.Type.systemGestures());
                left = Math.max(mandatory.left, navInsets.left); right = Math.max(mandatory.right, navInsets.right);
                bottom = Math.max(Math.max(mandatory.bottom, navInsets.bottom), gestures.bottom);
                top = Math.max(top, Math.max(gestures.top, insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top));
            } else {
                left = insets.getStableInsetLeft(); right = insets.getStableInsetRight();
                bottom = insets.getStableInsetBottom();
                top = Math.max(top, insets.getStableInsetTop());
            }
            if (Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
                left = Math.max(left, insets.getDisplayCutout().getSafeInsetLeft()); right = Math.max(right, insets.getDisplayCutout().getSafeInsetRight());
                top = Math.max(top, insets.getDisplayCutout().getSafeInsetTop());
                bottom = Math.max(bottom, insets.getDisplayCutout().getSafeInsetBottom());
            }
            safeLeft=left;safeRight=right;safeTop=top;safeBottom=bottom;
            updateMirrorLayout();positionDisplayTooltip();statusRail.requestLayout();controlRail.requestLayout();
            remoteInput.post(this::excludeLocalBackGestures);
            return insets;
        });
        root.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            if (r-l!=or-ol || b-t!=ob-ot) {view.post(view::requestApplyInsets);view.post(this::updateMirrorLayout);}
        });
        updateMirrorLayout();enterRemoteFullscreen(); root.requestApplyInsets();
        buildQuickPanel(p);
    }
    private void openSession(int token,Profile p,UsbDevice usb,Surface target) {
        session = new ScrcpySession(MainActivity.this, p, usb, target, new ScrcpySession.Listener() {
            private void ui(Runnable r) { runOnUiThread(() -> { if (token == generation) r.run(); }); }
            @Override public void status(String text) { ui(() -> updateConnectionStatus(text)); }
            @Override public void size(int w, int h) { ui(() -> {
                boolean changed=w!=videoWidth || h!=videoHeight;
                videoWidth = w; videoHeight = h;
                if(changed){zoom=1f;panX=panY=0f;}
                fitVideo(); updatePipParams();
            }); }
            @Override public void ready(String device) { ui(() -> {connectedDevice=device;updateConnectionStatus("● " + (p.viewOnly ? UiText.text(R.string.view_only) : UiText.text(R.string.connected)) + "\n" + device);syncOrientation();}); }
            @Override public void settingFailed(String key){ui(() -> {
                if(key.equals("forwardMic"))profile.forwardMic=false;else if(key.equals("forwardAudio"))profile.forwardAudio=false;
                persistRuntime();updateRuntimeSwitches();
            });}
            @Override public void warning(String message) { ui(() -> toast(message)); }
            @Override public void displayWarning(String message) { ui(() -> showDisplayTooltip(message)); }
            @Override public void error(String message) { ui(() -> disconnect(UiText.text(R.string.connection_ended) + message)); }
        });session.orientation(isLandscape());session.start();
    }
    private void updateConnectionStatus(String text) {
        connectionStatus.setText(text);connectionStatus.setTooltipText(text.replace('\n',' '));
    }
    private void fitVideo() {
        if (!mirroring || videoWidth == 0 || videoArea.getWidth() == 0 || videoArea.getHeight() == 0) return;
        applyZoom();
    }
    private float fitScale() {
        if (videoWidth <= 0 || videoHeight <= 0 || videoArea == null) return 0;
        int w = videoArea.getWidth(), h = videoArea.getHeight();
        if (w <= 0 || h <= 0) return 0;
        return Math.min((float) w / videoWidth, (float) h / videoHeight);
    }
    private float minZoom() { float fit = fitScale(); return fit <= 0 ? 1 : Math.min(1f, 1f / fit); }
    private float maxZoom() { float fit = fitScale(); return Math.max(6f, fit <= 0 ? 6f : 1f / fit); }
    private float zoomProgress(float value) {
        float low = minZoom(), high = maxZoom();
        if (high <= low * 1.0001f) return 0;
        return (float) (Math.log(value / low) / Math.log(high / low));
    }
    private float progressZoom(float progress) {
        float low = minZoom(), high = maxZoom();
        if (high <= low * 1.0001f) return low;
        return (float) (low * Math.pow(high / low, Math.max(0, Math.min(1, progress))));
    }
    private void setZoom(float value) {
        if (videoWidth <= 0) return;
        zoom = Math.max(minZoom(), Math.min(maxZoom(), value));
        applyZoom();
    }
    private void applyZoom() {
        float fit = fitScale();
        if (!mirroring || surface == null || fit <= 0) return;
        zoom = Math.max(minZoom(), Math.min(maxZoom(), zoom));
        int w = Math.max(1, Math.round(videoWidth * fit * zoom)), h = Math.max(1, Math.round(videoHeight * fit * zoom));
        FrameLayout.LayoutParams old = (FrameLayout.LayoutParams) surface.getLayoutParams();
        if (old.width != w || old.height != h) surface.setLayoutParams(new FrameLayout.LayoutParams(w, h, Gravity.CENTER));
        clampPan();
        surface.setTranslationX(panX); surface.setTranslationY(panY);
        updateInputFrame(); updateZoomUi(); updateZoomSlider();
        maybeShowPanHint();
    }
    private void maybeShowPanHint() {
        if (zoom <= 1.0001f || inPip || !mirroring || mirrorRoot == null
                || prefs.getBoolean("panHintShown", false)) return;
        prefs.edit().putBoolean("panHintShown", true).apply();
        hidePanHint();
        LinearLayout hint = column();
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(16), dp(10), dp(16), dp(10));
        hint.setBackground(background(0xe617232d, 14));
        TextView text = label(UiText.text(R.string.pan_hint), 13, TEXT);
        text.setGravity(Gravity.CENTER);
        hint.addView(text, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout dots = row();
        dots.setGravity(Gravity.CENTER);
        for (int i = 0; i < 2; i++) {
            TextView dot = label("●", 14, ACCENT);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            if (i == 0) lp.setMarginEnd(dp(26));
            dots.addView(dot, lp);
        }
        hint.addView(dots, new LinearLayout.LayoutParams(-2, -2));
        mirrorRoot.addView(hint, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        hint.setAlpha(0f); hint.setTranslationY(dp(8));
        hint.animate().alpha(1f).translationY(0).setDuration(180).start();
        panHintView = hint;
        panHintAnimator = ObjectAnimator.ofFloat(dots, "translationX", -dp(12), dp(12));
        panHintAnimator.setDuration(650);
        panHintAnimator.setRepeatMode(android.animation.ValueAnimator.REVERSE);
        panHintAnimator.setRepeatCount(android.animation.ValueAnimator.INFINITE);
        panHintAnimator.start();
        hint.postDelayed(this::hidePanHint, 3600);
    }
    private void hidePanHint() {
        if (panHintAnimator != null) { panHintAnimator.cancel(); panHintAnimator = null; }
        View hint = panHintView;
        panHintView = null;
        if (hint != null && hint.getParent() != null) {
            hint.animate().alpha(0f).setDuration(220).withEndAction(() -> {
                if (hint.getParent() != null) ((ViewGroup) hint.getParent()).removeView(hint);
            }).start();
        }
    }
    private void clampPan() {
        float fit = fitScale();
        if (fit <= 0) { panX = panY = 0; return; }
        float contentW = videoWidth * fit * zoom, contentH = videoHeight * fit * zoom;
        float limitX = Math.max(0, (contentW - videoArea.getWidth()) / 2f);
        float limitY = Math.max(0, (contentH - videoArea.getHeight()) / 2f);
        panX = Math.max(-limitX, Math.min(limitX, panX));
        panY = Math.max(-limitY, Math.min(limitY, panY));
    }
    private void panBy(float dx, float dy) {
        if (!mirroring || surface == null) return;
        panX += dx; panY += dy; clampPan();
        surface.setTranslationX(panX); surface.setTranslationY(panY);
        updateInputFrame(); updateZoomSlider();
    }
    private Rect contentRect() {
        float fit = fitScale();
        if (fit <= 0) return new Rect();
        int w = Math.round(videoWidth * fit * zoom), h = Math.round(videoHeight * fit * zoom);
        int left = Math.round((videoArea.getWidth() - w) / 2f + panX);
        int top = Math.round((videoArea.getHeight() - h) / 2f + panY);
        return new Rect(left, top, left + w, top + h);
    }
    private int statusBarHeight() {
        // Fullscreen may report zero visible status/gesture insets on some systems.
        int resource = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return resource == 0 ? dp(24) : Math.max(dp(24), getResources().getDimensionPixelSize(resource));
    }
    private ImageButton iconButton(int drawable,String description) {
        ImageButton button=new ImageButton(this);button.setImageResource(drawable);
        button.setContentDescription(description);button.setTooltipText(description);button.setPadding(dp(10),dp(9),dp(10),dp(9));
        button.setBackground(background(0xff17232d,8));return button;
    }
    private void updateInputFrame() {
        if(mirroring && remoteInput!=null && videoWidth>0)remoteInput.updateFrame(contentRect(),videoWidth,videoHeight,!profile.viewOnly);
    }
    private void updateZoomUi() {
        if(fitScale()<=0) return;
        String percent = Math.round(fitScale() * zoom * 100) + "%";
        if(quickTray!=null) quickTray.setZoomLabel(percent);
        if(zoomSlider!=null){zoomSlider.setLabel(percent);zoomSlider.setFitProgress(zoomProgress(1f));zoomSlider.setProgress(zoomProgress(zoom),false);}
    }
    private void updateZoomSlider() {
        if(!mirroring || zoomSlider==null) return;
        if(inPip){zoomSlider.setVisibility(View.GONE);return;}
        float fit = fitScale();
        if(fit<=0){zoomSlider.setVisibility(View.GONE);return;}
        // Keep the slider under the finger while zooming; moving or hiding it
        // mid-drag would interrupt the gesture.
        if(zoomSlider.isDragging()){zoomSlider.setProgress(zoomProgress(zoom),false);return;}
        int aw=videoArea.getWidth(),ah=videoArea.getHeight();
        Rect content=contentRect();
        int left=content.left,right=aw-content.right,top=content.top,bottom=ah-content.bottom;
        boolean vertical=Math.max(left,right)>=dp(60);
        boolean horizontal=!vertical && Math.max(top,bottom)>=dp(64);
        if(!vertical && !horizontal){zoomSlider.setVisibility(View.GONE);return;}
        int w,h,cx,cy;
        if(vertical){
            w=dp(56);h=Math.max(dp(160),Math.min(ah-dp(120),dp(280)));
            // Prefer the left bar: the right edge also holds the quick handle.
            cx=left>=right-dp(8)?left/2:aw-right/2;cy=ah/2;
        }else{
            h=dp(56);w=Math.max(dp(160),Math.min(aw-dp(96),dp(320)));
            cx=aw/2;cy=bottom>=top-dp(8)?ah-bottom/2:top/2;
        }
        zoomSlider.setVertical(vertical);
        zoomSlider.setVisibility(View.VISIBLE);
        int l=cx-w/2,t=cy-h/2;
        FrameLayout.LayoutParams old=(FrameLayout.LayoutParams)zoomSlider.getLayoutParams();
        if(old==null || old.width!=w || old.height!=h || old.leftMargin!=l || old.topMargin!=t){
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(w,h);
            lp.leftMargin=l;lp.topMargin=t;zoomSlider.setLayoutParams(lp);
        }
        zoomSlider.setFitProgress(zoomProgress(1f));
        zoomSlider.setProgress(zoomProgress(zoom),false);
    }
    private void buildQuickPanel(Profile p) {
        quickTray=new QuickActionTray(this,prefs,p.viewOnly,this::quickAction);
        mirrorRoot.addView(quickTray,new FrameLayout.LayoutParams(-1,-1));updateTrayViewport();updateZoomUi();
    }
    private void updateTrayViewport(){if(quickTray==null)return;FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-1,-1);lp.setMargins(safeLeft,safeTop,safeRight,safeBottom+(isLandscape()?0:dp(56)+(keyboardVisible&&remoteKeyboard!=null?remoteKeyboard.getHeight():0)));setFrame(quickTray,lp);}
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event){
        if(mirroring && quickTray!=null && event.getActionMasked()==android.view.MotionEvent.ACTION_DOWN)quickTray.outsideDown(event.getRawX(),event.getRawY());
        return super.dispatchTouchEvent(event);
    }
    private void quickAction(QuickActionTray.Action action) {
        if(remoteInput!=null)remoteInput.cancel();
        switch(action) {
            case BACK:if(session!=null)session.key(4);break;
            case HOME:if(session!=null)session.key(3);break;
            case RECENTS:if(session!=null)session.key(187);break;
            case LEFT:if(session!=null)session.rotate(false);break;
            case RIGHT:if(session!=null)session.rotate(true);break;
            case ZOOM_OUT:setZoom(zoom/1.25f);break;
            case ZOOM_IN:setZoom(zoom*1.25f);break;
            case FIT:setZoom(1f);break;
            case ACTUAL:float fit=fitScale();if(fit>0)setZoom(1f/fit);break;
            case NOTIFICATIONS:if(session!=null)session.expandNotifications();break;
            case SETTINGS:if(session!=null)session.expandSettings();break;
            case TEXT:inputText();break;
            case PIP:if(!enterPipIfPossible())toast(UiText.text(R.string.tray_pip_unavailable));break;
            case SCREEN_OFF:if(session!=null){session.setDisplayPower(false);showDisplayTooltip(UiText.text(R.string.tray_screen_off_requested));}break;
            case SCREEN_ON:if(session!=null){session.setDisplayPower(true);showDisplayTooltip(UiText.text(R.string.tray_screen_on_requested));}break;
            case POWER:if(session!=null)session.pressPowerKey();break;
            case DISCONNECT:confirmDisconnect();break;
        }
    }
    private void showDisplayTooltip(String message) {
        hideDisplayTooltip();
        if(!mirroring || mirrorRoot==null || inPip || backgrounded)return;
        TextView tip=label(message,13,TEXT);tip.setId(R.id.display_tooltip);tip.setGravity(Gravity.CENTER);
        tip.setPadding(dp(16),dp(10),dp(16),dp(10));tip.setMaxWidth(dp(480));
        tip.setBackground(background(0xf22b4658,12));tip.setElevation(dp(8));
        tip.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        displayTooltip=tip;mirrorRoot.addView(tip,new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL));
        positionDisplayTooltip();lifecycleHandler.postDelayed(dismissDisplayTooltip,3000);
    }
    private void positionDisplayTooltip() {
        if(displayTooltip==null)return;
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)displayTooltip.getLayoutParams();
        int side=Math.max(safeLeft,safeRight)+dp(12);lp.leftMargin=side;lp.rightMargin=side;lp.topMargin=safeTop+dp(12);
        displayTooltip.setLayoutParams(lp);
    }
    private void hideDisplayTooltip() {
        lifecycleHandler.removeCallbacks(dismissDisplayTooltip);
        if(displayTooltip!=null && displayTooltip.getParent()!=null)((ViewGroup)displayTooltip.getParent()).removeView(displayTooltip);
        displayTooltip=null;
    }
    private void refreshQuickPanelTexts() {
        if(quickTray!=null)quickTray.refreshTexts();
        if(zoomSlider!=null)zoomSlider.setContentDescription(UiText.text(R.string.zoom_slider));
        updateZoomUi();
    }
    private void updateMirrorLayout() {
        if(inPip){applyPipLayout();return;}
        if(!mirroring || mirrorBody==null) return;
        boolean landscape=isLandscape();
        if(landscapeLayout!=landscape) {
            landscapeLayout=landscape;
            if(landscape) {
                detach(connectionStatus);statusRail.addView(connectionStatus);
                for(View key:navigationKeys){detach(key);if(profile.showNavigation)controlRail.addView(key);}
                for(View key:actionKeys){detach(key);controlRail.addView(key);}
            } else {
                detach(connectionStatus);dock.addView(connectionStatus,new FrameLayout.LayoutParams(dp(90),-1,Gravity.START|Gravity.CENTER_VERTICAL));
                for(int i=0;i<navigationKeys.size();i++) {
                    View key=navigationKeys.get(i);detach(key);
                    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(48),dp(44));
                    if(i<2)lp.setMarginEnd(dp(4));if(profile.showNavigation)navigation.addView(key,lp);
                }
                for(int i=0;i<actionKeys.size();i++) {
                    View key=actionKeys.get(i);detach(key);
                    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(44),dp(44));
                    if(i==0)lp.setMarginEnd(dp(4));mirrorActions.addView(key,lp);
                }
            }
        }
        // Always restore control visibility: PiP hides the dock and rails
        // without changing the orientation, so an orientation-only update
        // would leave them hidden after the user returns.
        dock.setVisibility(landscape?View.GONE:View.VISIBLE);
        statusRail.setVisibility(landscape?View.VISIBLE:View.GONE);controlRail.setVisibility(landscape?View.VISIBLE:View.GONE);
        int left=landscape?Math.max(dp(52),safeLeft+dp(8)):safeLeft;
        int railRight=landscape?Math.max(dp(56),safeRight+dp(8)):safeRight;
        int right=railRight;
        FrameLayout.LayoutParams body=new FrameLayout.LayoutParams(-1,-1);
        body.setMargins(left,safeTop,right,safeBottom+(landscape?0:dp(48)));
        setFrame(mirrorBody,body);
        FrameLayout.LayoutParams bottom=new FrameLayout.LayoutParams(-1,dp(48),Gravity.BOTTOM);
        bottom.setMargins(safeLeft,0,safeRight,safeBottom);setFrame(dock,bottom);
        // Rails occupy the original status/cutout band. Their contents avoid the
        // actual camera rectangles instead of wasting that whole side's height.
        setFrame(statusRail,new FrameLayout.LayoutParams(left,-1,Gravity.LEFT));
        FrameLayout.LayoutParams railFrame=new FrameLayout.LayoutParams(railRight,-1,Gravity.RIGHT);
        setFrame(controlRail,railFrame);
        if(quickTray!=null){quickTray.setVisibility(View.VISIBLE);updateTrayViewport();}
        boolean side=keyboardVisible && landscape;
        mirrorBody.setOrientation(side?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        LinearLayout.LayoutParams vp=(LinearLayout.LayoutParams)videoArea.getLayoutParams();
        int w=side?0:-1,h=side?-1:0;
        if(vp.width!=w || vp.height!=h){vp.width=w;vp.height=h;vp.weight=1;videoArea.setLayoutParams(vp);}
        int keyboardWidth=side?Math.min(dp(420),Math.round(mirrorBody.getWidth()*.48f)):-1;
        LinearLayout.LayoutParams kp=(LinearLayout.LayoutParams)remoteKeyboard.getLayoutParams();
        int keyboardHeight=side?-1:-2;
        if(kp.width!=keyboardWidth || kp.height!=keyboardHeight){kp.width=keyboardWidth;kp.height=keyboardHeight;remoteKeyboard.setLayoutParams(kp);}
        remoteKeyboard.setFillHeight(side);videoArea.post(this::fitVideo);
    }
    private boolean isLandscape() { return getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE; }
    private void detach(View view) { if(view.getParent()!=null)((ViewGroup)view.getParent()).removeView(view); }
    private void setFrame(View view,FrameLayout.LayoutParams next) {
        FrameLayout.LayoutParams old=(FrameLayout.LayoutParams)view.getLayoutParams();
        if(old==null || old.width!=next.width || old.height!=next.height || old.gravity!=next.gravity
                || old.leftMargin!=next.leftMargin || old.topMargin!=next.topMargin
                || old.rightMargin!=next.rightMargin || old.bottomMargin!=next.bottomMargin)view.setLayoutParams(next);
    }
    private void syncOrientation() {
        if(mirroring && session!=null)session.orientation(isLandscape());
    }
    private void showKeyboard(boolean visible) {
        if(!mirroring || profile.viewOnly)return;
        remoteInput.cancel();keyboardVisible=visible;
        if(!visible)remoteKeyboard.reset();
        remoteKeyboard.setVisibility(visible?View.VISIBLE:View.GONE);keyboardToggle.setSelected(visible);
        keyboardToggle.setBackground(background(visible?0xff34594e:0xff17232d,8));updateMirrorLayout();
    }
    private void inputText() {
        if(!mirroring || profile.viewOnly || session==null || textDialog!=null)return;
        remoteInput.cancel();final int token=generation;final ScrcpySession target=session;
        LinearLayout body=configPanel(UiText.text(R.string.enter_text),UiText.text(R.string.use_your_local_input_method_then_send_to_the_remote_device_up_to));
        add(body,label(UiText.text(R.string.text),11,MUTED),-2);gap(body,4);
        EditText editor=new EditText(this);editor.setTextColor(TEXT);editor.setTextSize(16);editor.setHintTextColor(MUTED);
        editor.setPadding(dp(12),dp(10),dp(12),dp(10));editor.setBackground(background(0xff0e1921,10));
        editor.setHint(UiText.text(R.string.enter_text_to_send_to_the_remote_device));editor.setContentDescription(UiText.text(R.string.text_to_send));
        editor.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        editor.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);editor.setGravity(Gravity.TOP);add(body,editor,120);
        TextView error=inputError(body,editor);
        LinearLayout actions=row();Button cancel=button(UiText.text(R.string.cancel),false),send=button(UiText.text(R.string.send),true);
        configAction(actions,cancel,1,false);configAction(actions,send,1.4f,true);
        Dialog dialog=showConfigDialog(editorPanel(body,actions),dp(320));textDialog=dialog;
        dialog.setOnDismissListener(ignored -> {if(textDialog==dialog)textDialog=null;});
        cancel.setOnClickListener(v -> dismissEditorDialog(dialog));
        send.setOnClickListener(v -> {
            if(!mirroring || generation!=token || session!=target){dismissEditorDialog(dialog);return;}
            try {target.paste(editor.getText().toString());dismissEditorDialog(dialog);}
            catch(IllegalArgumentException e){showInputError(error,UiText.error(e));}
        });
    }
    private void pasteClipboard() {
        if(!mirroring || session==null || profile.viewOnly)return;
        android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
        android.content.ClipData clip=clipboard.getPrimaryClip();
        if(clip==null || clip.getItemCount()==0){toast(UiText.text(R.string.clipboard_is_empty));return;}
        try {session.paste(clip.getItemAt(0).coerceToText(this).toString());}
        catch(IllegalArgumentException e){toast(UiText.error(e));}
    }
    private void enterRemoteFullscreen() {
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams attrs = getWindow().getAttributes();
            attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(attrs);
        }
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                controller.hide(WindowInsets.Type.systemBars());
            }
        }
    }
    private void excludeLocalBackGestures() {
        if (Build.VERSION.SDK_INT >= 29 && mirroring && remoteInput!=null && remoteInput.getWidth() > 0) {
            // Full-height exclusion is permitted while navigation bars are hidden
            // with transient-by-swipe behavior. Mandatory top/bottom zones remain local.
            remoteInput.setSystemGestureExclusionRects(java.util.Collections.singletonList(new Rect(0,0,remoteInput.getWidth(),remoteInput.getHeight())));
        }
    }
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus && mirroring) enterRemoteFullscreen();
    }
    private void confirmDisconnect() {
        if (!mirroring || disconnectDialog!=null) return;
        remoteInput.cancel(); final int token=generation;
        LinearLayout panel=configPanel(UiText.text(R.string.disconnect_2),UiText.text(R.string.this_will_end_the_current_remote_session));
        LinearLayout actions=row();Button cancel=button(UiText.text(R.string.cancel),false), confirm=button(UiText.text(R.string.confirm_disconnect),false);
        cancel.setId(R.id.disconnect_cancel);confirm.setId(R.id.disconnect_confirm);
        confirm.setTextColor(BG);confirm.setBackground(background(0xffef9292,14));
        configAction(actions,cancel,1,false);configAction(actions,confirm,1.4f,true);add(panel,actions,-2);
        Dialog dialog=showConfigDialog(panel,-2);disconnectDialog=dialog;
        dialog.setOnDismissListener(ignored -> {if(disconnectDialog==dialog)disconnectDialog=null;});
        cancel.setOnClickListener(v -> dialog.dismiss());
        confirm.setOnClickListener(v -> {
            dialog.dismiss();if(mirroring && generation==token)disconnect(null);
        });
    }
    private void disconnect(String error) {
        boolean wasMirroring = mirroring;
        Profile lastProfile = profile;
        activeUsb=null;
        permissionForRuntimeMic=false;
        if(choicePopup!=null)choicePopup.dismiss();
        Dialog settings=settingsDialog;settingsDialog=null;if(settings!=null)settings.dismiss();
        Dialog dialog=disconnectDialog;disconnectDialog=null;if(dialog!=null)dialog.dismiss();
        Dialog editor=textDialog;textDialog=null;dismissEditorDialog(editor);
        if(remoteInput!=null)remoteInput.cancel();
        if(remoteKeyboard!=null)remoteKeyboard.reset();
        hidePanHint();
        stopKeepAlive();
        generation++; mirroring=false;keyboardVisible=false;
        ScrcpySession s = session; session = null; if (s != null) s.closeGracefully();
        errorMessage = error; showForm();
        // If the connection ended while the app was in the background, retry
        // with the same profile when the user comes back instead of leaving
        // them on the start screen.
        if (wasMirroring && backgrounded && lastProfile != null) {
            reconnectProfile = lastProfile;
            reconnectPending = true;
        }
    }
    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);if(pairingDialog!=null)pairingDialog.resize();boolean languageChanged=UiText.refresh();
        if(mirroring){remoteInput.cancel();remoteKeyboard.reset();syncOrientation();mirrorBody.post(() -> {updateMirrorLayout();mirrorRoot.requestApplyInsets();});if(languageChanged)refreshMirrorLanguage();}
        else if(languageChanged)refreshFormLanguage();
    }
    @Override protected void onStart() {
        super.onStart();
        backgrounded=false;
        lifecycleHandler.removeCallbacks(backgroundDisconnect);
        stopKeepAlive();
        if (reconnectPending && reconnectProfile != null && !mirroring) {
            Profile retry = reconnectProfile;
            reconnectProfile = null; reconnectPending = false; errorMessage = null;
            connectProfile(retry);
        }
    }
    @Override protected void onStop() {
        super.onStop();
        backgrounded=true;hideDisplayTooltip();
        if (!mirroring) return;
        // PiP keeps the activity visible; the grace period only applies once
        // the app really is in the background.
        long grace = backgroundGraceMillis();
        if (!inPip && grace > 0) lifecycleHandler.postDelayed(backgroundDisconnect, grace);
        startKeepAlive();
    }
    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (!mirroring) return;
        // Start the foreground service while the activity is still allowed to
        // do so, then let the system show the floating window if enabled.
        startKeepAlive();
        if (!inPip && pipOnLeave()) enterPipIfPossible();
    }
    private boolean pipOnLeave() { return prefs.getBoolean("pipOnLeave", true); }
    private boolean audioKeepAliveEnabled() { return prefs.getBoolean("audioKeepAlive", true); }
    private int backgroundGraceSeconds() { return prefs.getInt("backgroundGraceSeconds", 60); }
    private long backgroundGraceMillis() { return backgroundGraceSeconds() * 1000L; }
    private void startKeepAlive() {
        if (!mirroring) return;
        if (!keepAliveStarted) {
            keepAliveStarted = true;
            try { startForegroundService(new Intent(this, RemoteSessionService.class)); }
            catch (RuntimeException e) { keepAliveStarted = false; }
        }
        // The audio channel is a fallback for the no-PiP path; PiP already
        // keeps the activity and process active.
        if (audioKeepAliveEnabled() && !pipOnLeave()) startKeepAliveAudio();
        else stopKeepAliveAudio();
    }
    private void stopKeepAlive() {
        stopKeepAliveAudio();
        if (!keepAliveStarted) return;
        keepAliveStarted = false;
        try { stopService(new Intent(this, RemoteSessionService.class)); }
        catch (RuntimeException ignored) {}
    }
    private void startKeepAliveAudio() {
        if (keepAliveAudio != null) return;
        try {
            int rate = 44100, frames = rate;
            byte[] silence = new byte[frames * 2];
            AudioTrack track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(rate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(silence.length)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build();
            // A static track reports STATE_NO_STATIC_DATA until its buffer is
            // filled; write first, then check initialization.
            int written = track.write(silence, 0, silence.length);
            if (written != silence.length || track.getState() != AudioTrack.STATE_INITIALIZED) {
                android.util.Log.w("ScrcpyKeepAlive", "audio state=" + track.getState() + " written=" + written);
                track.release(); return;
            }
            track.setLoopPoints(0, frames, -1);
            track.setVolume(0f);
            track.play();
            keepAliveAudio = track;
        } catch (RuntimeException e) {
            android.util.Log.w("ScrcpyKeepAlive", "silent audio failed", e);
        }
    }
    private void stopKeepAliveAudio() {
        AudioTrack track = keepAliveAudio;
        keepAliveAudio = null;
        if (track == null) return;
        try { track.stop(); } catch (RuntimeException ignored) {}
        try { track.release(); } catch (RuntimeException ignored) {}
    }
    private boolean enterPipIfPossible() {
        if (!mirroring || videoWidth <= 0 || videoHeight <= 0 || isInPictureInPictureMode()) return false;
        try { return enterPictureInPictureMode(pipParams(videoWidth, videoHeight)); }
        catch (RuntimeException e) { return false; }
    }
    private PictureInPictureParams pipParams(int w, int h) {
        float ratio = (float) w / h;
        if (ratio < 0.418f) w = Math.round(h * 0.418f);
        else if (ratio > 2.39f) h = Math.round(w / 2.39f);
        return new PictureInPictureParams.Builder().setAspectRatio(new Rational(w, h)).build();
    }
    private void updatePipParams() {
        if (!inPip || videoWidth <= 0 || videoHeight <= 0) return;
        try { setPictureInPictureParams(pipParams(videoWidth, videoHeight)); }
        catch (RuntimeException ignored) {}
    }
    private void applyPipLayout() {
        if (mirrorRoot == null || mirrorBody == null) return;
        setFrame(mirrorBody, new FrameLayout.LayoutParams(-1, -1));
        if (dock != null) dock.setVisibility(View.GONE);
        if (statusRail != null) statusRail.setVisibility(View.GONE);
        if (controlRail != null) controlRail.setVisibility(View.GONE);
        if (quickTray != null) quickTray.setVisibility(View.GONE);
        if (zoomSlider != null) zoomSlider.setVisibility(View.GONE);
        fitVideo();
    }
    @Override public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration config) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, config);
        inPip = isInPictureInPictureMode;
        if (!mirroring) return;
        if (inPip) {
            hideDisplayTooltip();showKeyboard(false);
            applyPipLayout();
        } else {
            stopKeepAlive();
            if (mirrorBody != null) mirrorBody.post(() -> { updateMirrorLayout(); if (mirrorRoot != null) mirrorRoot.requestApplyInsets(); });
            updateZoomUi();
            updateZoomSlider();
        }
    }
    @Override protected void onDestroy() { lifecycleHandler.removeCallbacks(backgroundDisconnect); hidePanHint(); hideDisplayTooltip(); stopKeepAlive(); if(pairingDialog!=null)pairingDialog.close(); if(appSettingsDialog!=null)appSettingsDialog.dismiss();if(choicePopup!=null)choicePopup.dismiss();cancelUsbPermission();unregisterReceiver(usbEvents);if (session != null) session.close(); super.onDestroy(); }
    @Override protected void onResume(){
        super.onResume();resumed=true;stopKeepAlive();completeUsbPermission();
        if(!mirroring && usbPicker!=null)updateTransportUi();
        if(inPip && !isInPictureInPictureMode()){
            // Some systems skip the PiP callback when the window is expanded.
            inPip=false;updateMirrorLayout();updateZoomUi();updateZoomSlider();
        }
    }
    @Override protected void onPause(){resumed=false;super.onPause();}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);usbAttachedIntent(intent);}
    @Override public void onBackPressed() {
        if (mirroring) {
            android.util.Log.d("RemoteGesture", "LOCAL_BACK_FORWARD");
            if (session != null) session.key(4);
        } else super.onBackPressed();
    }
    private void updateSystemBack() {
        if (Build.VERSION.SDK_INT < 33) return;
        if (mirroring && remoteBackCallback == null) {
            remoteBackCallback = this::onBackPressed;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, remoteBackCallback);
        } else if (!mirroring && remoteBackCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(remoteBackCallback);
            remoteBackCallback = null;
        }
    }
    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }
}
