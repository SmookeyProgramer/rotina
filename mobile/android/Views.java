package br.com.rotina.android;

import android.app.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

/** Renderizador de controles do Android para a descrição de tela enviada pelo Rust. */
final class Views {
    private static final int MATCH = -1, WRAP = -2;
    final RotinaActivity a;
    final LinearLayout root, body;
    final ScrollView scroll;
    private static final int ink=0xfff4efe3, paper=0xff0f0f10, sheet=0xff1b1b1c,
        accent=0xffd5b57c, tint=0xff362e22, muted=0xffb7b3ab, edge=0xff3e3d3c,
        danger=0xfff1978d, buttonFill=0xff252525;
    private LinearLayout header;
    private Button saveQuota;
    private int firstWeekday;
    private final Map<View,String> conditional=new LinkedHashMap<>();
    private final List<Button> presets=new ArrayList<>();
    private TextView weeklyTotal;
    private void updateTotal(){
        int count=0;
        for(int i=0;i<7;i++)if(((CheckBox)fields.get("w"+i)).isChecked())count++;
        int n=0;
        try {n=Integer.parseInt(((EditText)fields.get("times")).getText().toString());}
        catch(NumberFormatException ignored){}
        for(int i=0;i<presets.size();i++){
            Button b=presets.get(i);
            boolean active=count==i+1;
            if(b.isSelected()!=active){
                b.setSelected(active);
                surface(b,active?tint:buttonFill,active?accent:edge);
                b.setTextColor(active?accent:ink);
            }
        }
        weeklyTotal.setText(count==0?"Marque pelo menos um dia da semana.":n<1||n>999?"Confira quantas vezes por dia.":
            (count*n)+"x na semana ativa · "+n+"x em cada dia marcado");
    }
    private void setupFrequency(){
        boolean task=fields.containsKey("frequency");
        Spinner unit=(Spinner)fields.get(task?"frequency":"unit");
        java.util.function.IntConsumer show=pos->{
            for(Map.Entry<View,String> item:conditional.entrySet()){
                boolean visible;
                switch(item.getValue()){
                    case "slots":case "timed":case "flexible":case "exceptionTime":continue;
                    case "once":visible=pos==0;break;
                    case "multiple":visible=pos>0;break;
                    case "cycle":visible=pos>=2;break;
                    default:visible=pos==(task?3:1);
                }
                item.getKey().setVisibility(visible?View.VISIBLE:View.GONE);
            }
        };
        show.accept(unit.getSelectedItemPosition());
        unit.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> p,View v,int pos,long id){show.accept(pos);}
            public void onNothingSelected(AdapterView<?> p){}
        });
        for(int i=0;i<7;i++)((CheckBox)fields.get("w"+i)).setOnCheckedChangeListener((b,c)->updateTotal());
        EditText times=(EditText)fields.get("times");
        Runnable update=()->{
            if(fields.containsKey("extra")){
                boolean many=!"1".equals(times.getText().toString().trim());
                boolean free=((CheckBox)fields.get("flexible")).isChecked();
                boolean cancel=((CheckBox)fields.get("cancel")).isChecked();
                for(Map.Entry<View,String> item:conditional.entrySet()){
                    boolean visible;
                    switch(item.getValue()){
                        case "timed":visible=!free;break;
                        case "flexible":visible=free;break;
                        case "slots":visible=!free && many;break;
                        case "exceptionTime":visible=!cancel;break;
                        default:continue;
                    }
                    item.getKey().setVisibility(visible?View.VISIBLE:View.GONE);
                }
            }
            updateTotal();
        };
        if(!task){
            ((CheckBox)fields.get("flexible")).setOnCheckedChangeListener((b,c)->update.run());
            ((CheckBox)fields.get("cancel")).setOnCheckedChangeListener((b,c)->update.run());
        }
        times.addTextChangedListener(new TextWatcher(){
            public void onTextChanged(CharSequence s,int p,int b,int c){}
            public void beforeTextChanged(CharSequence s,int p,int b,int c){}
            public void afterTextChanged(Editable s){update.run();}
        });
        update.run();
    }
    private boolean formButtons;
    private final LinkedHashMap<String,View> fields = new LinkedHashMap<>();
    private final Map<String,TextView> details = new HashMap<>();
    private final Map<String,ProgressBar> bars = new HashMap<>();
    private String original;
    boolean draft;
    TextView capacity;
    private int maximum;
    private String day;

    Views(RotinaActivity activity) {
        a = activity;
        root = stack(false);
        root.setBackgroundColor(paper);
        scroll = new ScrollView(a);
        body = new LinearLayout(a) {
            @Override protected void onMeasure(int widthSpec,int heightSpec) {
                int margin=Math.max(dp(16),(MeasureSpec.getSize(widthSpec)-dp(660))/2);
                if(getPaddingLeft()!=margin)setPadding(margin,dp(8),margin,dp(32));
                super.onMeasure(widthSpec,heightSpec);
            }
        };
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.setFillViewport(true);
        body.setFocusableInTouchMode(true);
        scroll.addView(body, MATCH, WRAP);
        root.setOnApplyWindowInsetsListener((v,insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets b = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(b.left,b.top,b.right,b.bottom);
            } else v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        if (Build.VERSION.SDK_INT < 30) root.setFitsSystemWindows(true);
        if (Build.VERSION.SDK_INT >= 30) {
            a.getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController ctl = a.getWindow().getInsetsController();
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if (ctl != null) ctl.setSystemBarsAppearance(0, light);
        }
    }

    private int dp(int value) { return Math.round(value * a.getResources().getDisplayMetrics().density); }
    private LinearLayout stack(boolean horizontal) {
        LinearLayout v = new LinearLayout(a);
        v.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        v.setGravity(horizontal ? Gravity.CENTER_VERTICAL : Gravity.START);
        return v;
    }
    private GradientDrawable rounded(int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color); bg.setCornerRadius(dp(10));
        return bg;
    }
    private GradientDrawable outlined(int fill,int stroke){
        GradientDrawable bg=rounded(fill);
        bg.setStroke(dp(1),stroke);
        return bg;
    }
    private void surface(Button b,int fill,int stroke){
        b.setBackgroundTintList(null);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x4da28a62),
            outlined(fill,stroke),rounded(Color.WHITE)));
        b.setStateListAnimator(null);
    }
    private TextView heading(String name,int size){
        TextView v=label(name,size,true);
        v.setTypeface(Typeface.SERIF);
        if(Build.VERSION.SDK_INT>=28)v.setAccessibilityHeading(true);
        return v;
    }
    private TextView pageTitle(String name){
        float size=android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,25,
            a.getResources().getDisplayMetrics());
        TextView title=new TextView(a){
            @Override protected void onMeasure(int widthSpec,int heightSpec){
                int available=MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight();
                float natural=getPaint().measureText(name)*size/getTextSize();
                float factor=available>0 && natural>available ? Math.max(.84f,(available-2)/natural) : 1f;
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,size*factor);
                super.onMeasure(widthSpec,heightSpec);
            }
        };
        title.setText(name);title.setTextColor(ink);title.setTypeface(Typeface.SERIF);
        title.setPadding(dp(4),dp(7),dp(4),dp(6));
        if(Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        return title;
    }
    private int color(String value) {
        try { return Color.parseColor(value); } catch (IllegalArgumentException e) { return accent; }
    }
    private TextView label(String str, int size, boolean bold) {
        TextView v = new TextView(a);
        v.setText(str); v.setTextSize(size); v.setTextColor(bold ? ink : muted);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(dp(4),dp(7),dp(4),dp(6));
        return v;
    }
    private void add(View child) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH,WRAP);
        p.setMargins(0,dp(4),0,dp(4));
        body.addView(child,p);
    }
    private void part(LinearLayout row, View v) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0,WRAP,1f);
        p.setMargins(dp(2),0,dp(2),0); row.addView(v,p);
    }
    private Button button(String title,String key,boolean primary) {
        Button b = new Button(a);
        b.setText(title); b.setAllCaps(false); b.setTextSize(14);
        b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(dp(48));
        boolean destructive=key.startsWith("del_")||key.equals("clear")||key.startsWith("stop:")||key.startsWith("omit:");
        b.setTextColor(primary ? paper : destructive ? danger : ink);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        surface(b,primary?accent:buttonFill,primary?accent:edge);
        if("plan".equals(key))saveQuota=b;
        b.setPadding(dp(4),dp(9),dp(4),dp(9));
        b.setOnClickListener(v -> {
            if ("choose".equals(key)) dayPicker(day,s -> a.press("date:"+s));
            else a.press(key);
        });
        return b;
    }
    private ProgressBar bar(int n,int max,int color) {
        ProgressBar b = new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
        b.setMax(Math.max(1,max)); b.setProgress(n);
        b.setProgressTintList(ColorStateList.valueOf(color));
        b.setProgressBackgroundTintList(ColorStateList.valueOf(edge));
        b.setMinimumHeight(dp(8));add(b);
        return b;
    }
    private void dayPicker(String value, java.util.function.Consumer<String> callback) {
        Calendar c = Calendar.getInstance();
        try {
            java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("dd/MM/yyyy",Locale.ROOT);
            fmt.setLenient(false);
            c.setTime(fmt.parse(value));
        } catch (Exception ignored) {}
        new DatePickerDialog(a,(v,y,m,d) -> callback.accept(String.format(Locale.ROOT,"%02d/%02d/%04d",d,m+1,y)),
            c.get(Calendar.YEAR),c.get(Calendar.MONTH),c.get(Calendar.DAY_OF_MONTH)).show();
    }
    private EditText input(String key,String name,String value,String type) {
        TextView title=label(name,15,true);
        body.addView(title,MATCH,WRAP);
        EditText e = new EditText(a);
        e.setId(View.generateViewId()); title.setLabelFor(e.getId());
        e.setTextSize(17);e.setTextColor(ink); e.setHintTextColor(muted);
        StateListDrawable bg=new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused},outlined(sheet,accent));
        bg.addState(new int[]{},outlined(sheet,edge));
        e.setBackground(bg);
        e.setMinimumHeight(dp(48));
        e.setHighlightColor(0x665d5138);
        e.setPadding(dp(12),dp(10),dp(12),dp(10));
        e.setSingleLine(!type.equals("multi"));
        if (type.equals("multi")) { e.setMinLines(3); e.setGravity(Gravity.TOP); }
        if (type.equals("number")) e.setInputType(InputType.TYPE_CLASS_NUMBER);
        if (type.equals("date")) e.setHint("dd/mm/aaaa");
        if (type.equals("time")) e.setHint("hh:mm");
        if (type.equals("duration")) e.setHint("min ou h:mm");
        e.setText(value);fields.put(key,e);
        if (type.equals("date") || type.equals("time")) {
            LinearLayout row = stack(true);
            part(row,e);
            Button picker = button(type.equals("date") ? "Calendário" : "Relógio","",false);
            picker.setContentDescription(picker.getText()+" · "+name);
            picker.setOnClickListener(v -> {
                if (type.equals("date")) dayPicker(e.getText().toString(),s -> e.setText(s));
                else {
                    int h=0,m=0;
                    try {
                        String[] t=e.getText().toString().split(":");
                        h=Math.floorMod(Integer.parseInt(t[0]),24);
                        m=Math.floorMod(Integer.parseInt(t[1]),60);
                    } catch (Exception ignored) {}
                    new TimePickerDialog(a,(clock,hour,minute) -> e.setText(String.format(Locale.ROOT,"%02d:%02d",hour,minute)),h,m,true).show();
                }
            });
            row.addView(picker,dp(104),WRAP);add(row);
        } else add(e);
        return e;
    }
    private void summary(JSONArray x)throws JSONException {
        LinearLayout card=stack(false);
        card.setBackground(outlined(sheet,edge));
        card.setPadding(dp(12),dp(12),dp(12),dp(12));
        boolean wideText=a.getResources().getConfiguration().fontScale>1.2f;
        LinearLayout metrics=stack(!wideText);
        String[] labels={"Planejado","Realizado","Livre"};
        for(int i=0;i<3;i++){
            LinearLayout group=stack(wideText);
            TextView label=label(labels[i],13,false);
            TextView value=label(x.getString(i+1),22,true);
            value.setTypeface(Typeface.SERIF);
            value.setTextColor(i==1?accent:ink);
            if(wideText){
                part(group,label);part(group,value);
                metrics.addView(group,MATCH,WRAP);
            }else{
                label.setPadding(dp(2),0,0,0);
                value.setPadding(dp(2),dp(4),0,dp(7));
                group.addView(label);group.addView(value);part(metrics,group);
            }
        }
        card.addView(metrics,MATCH,WRAP);
        ProgressBar progress=new ProgressBar(a,null,android.R.attr.progressBarStyleHorizontal);
        progress.setMax(x.getInt(5));progress.setProgress(x.getInt(4));
        progress.setProgressTintList(ColorStateList.valueOf(accent));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(edge));
        progress.setContentDescription("Tempo planejado no período");
        card.addView(progress,MATCH,dp(9));add(card);
    }
    private void block(JSONArray x)throws JSONException {
        String title=x.getString(1);
        LinearLayout card=stack(false);
        card.setBackground(outlined(sheet,edge));card.setPadding(dp(12),dp(6),dp(12),dp(10));
        LinearLayout top=stack(true);
        TextView time=label(x.getString(4),15,true);
        time.setTextColor(accent);
        part(top,time);
        Button options=button("•••","",false);
        surface(options,sheet,sheet);
        options.setContentDescription("Opções de "+title);
        JSONArray more=x.getJSONArray(7);
        options.setOnClickListener(v -> {
            PopupMenu menu=new PopupMenu(a,options);
            for(int i=0;i<more.length();i++){
                JSONArray action=more.optJSONArray(i);
                menu.getMenu().add(action.optString(0)).setOnMenuItemClickListener(item -> {
                    a.press(action.optString(1));return true;
                });
            }
            menu.show();
        });
        top.addView(options,dp(48),dp(48));
        card.addView(top,MATCH,WRAP);
        TextView name=label(title,18,true);
        name.setPadding(dp(4),0,dp(4),dp(4));
        if(x.getBoolean(5)){name.setTextColor(muted);name.setPaintFlags(name.getPaintFlags()|Paint.STRIKE_THRU_TEXT_FLAG);}
        card.addView(name,MATCH,WRAP);
        LinearLayout bottom=stack(true);
        View marker=new View(a);
        marker.setBackground(rounded(color(x.getString(3))));
        bottom.addView(marker,dp(4),dp(22));
        part(bottom,label(x.getString(2),14,false));
        Button done=button(x.getBoolean(5)?"Reabrir":"Concluir",x.getString(6),false);
        done.setContentDescription(done.getText()+" · "+title);
        done.setTextColor(x.getBoolean(5)?muted:accent);
        bottom.addView(done,dp(96),WRAP);
        card.addView(bottom,MATCH,WRAP); add(card);
    }
    private void node(JSONArray x) throws JSONException {
        String type=x.getString(0), key=x.optString(1);
        switch(type) {
            case "form_buttons": formButtons=true;break;
            case "weekly": firstWeekday=body.getChildCount();break;
            case "presets": {
                JSONArray masks=x.getJSONArray(1);
                LinearLayout row=null;
                for(int i=0;i<masks.length();i++){
                    if(i%4==0){row=stack(true);add(row);}
                    int mask=masks.getInt(i);
                    Button b=button(Integer.toString(i+1),"",false);
                    b.setContentDescription((i+1)+(i==0?" dia por semana":" dias por semana"));
                    b.setOnClickListener(v->{
                        for(int j=0;j<7;j++)((CheckBox)fields.get("w"+j)).setChecked((mask&(1<<j))!=0);
                    });
                    presets.add(b);part(row,b);
                }
                weeklyTotal=label("",15,true);
                weeklyTotal.setTextColor(accent);
                add(weeklyTotal);
                break;
            }
            case "end_weekly": {
                for(int i=firstWeekday;i<body.getChildCount();i++)conditional.put(body.getChildAt(i),"weekly");
                break;
            }
            case "head": {
                TextView h=heading(key,21);
                h.setPadding(dp(2),dp(17),0,dp(4));body.addView(h,MATCH,WRAP);break;
            }
            case "motto": {
                TextView h=label(key,12,false);h.setGravity(Gravity.CENTER);
                h.setTypeface(Typeface.SERIF);h.setLetterSpacing(.13f);h.setTextColor(accent);
                h.setPadding(0,dp(28),0,dp(4));add(h);break;
            }
            case "tools": {
                LinearLayout shortcuts=stack(true);
                if(!x.getBoolean(1)){
                    Button now=button("Hoje","today",false);surface(now,paper,paper);now.setTextColor(accent);
                    shortcuts.addView(now,dp(62),WRAP);
                }
                Button print=button("Imprimir","tab:7",false);
                surface(print,paper,paper);print.setTextColor(accent);
                shortcuts.addView(print,dp(82),WRAP);
                Configuration config=a.getResources().getConfiguration();
                if(config.fontScale<=1.1f && (config.screenWidthDp>=410 || x.getBoolean(1)))header.addView(shortcuts);
                else {shortcuts.setGravity(Gravity.END);add(shortcuts);}
                break;
            }
            case "summary": summary(x);break;
            case "block": block(x);break;
            case "text": body.addView(label(key,15,false),MATCH,WRAP);break;
            case "card": {
                LinearLayout row=stack(true); row.setBackground(outlined(sheet,edge)); row.setPadding(dp(10),dp(8),dp(8),dp(8));
                View marker=new View(a);marker.setBackground(rounded(color(x.getString(3))));
                row.addView(marker,dp(5),MATCH);
                LinearLayout panel=stack(false);
                panel.addView(label(key,18,true));
                if (!x.getString(2).isEmpty()) panel.addView(label(x.getString(2),15,false));
                part(row,panel);add(row);break;
            }
            case "bar": bar(x.getInt(1),x.getInt(2),color(x.getString(3)));break;
            case "primary": add(button(key,x.getString(2),true));break;
            case "row": case "modes": {
                LinearLayout row=stack(true); JSONArray buttons=x.getJSONArray(1);
                boolean segmented=type.equals("modes");
                if(segmented){row.setBackground(rounded(sheet));row.setPadding(dp(2),dp(2),dp(2),dp(2));}
                for(int i=0;i<buttons.length();i++) {
                    JSONArray def=buttons.getJSONArray(i);
                    boolean active=x.optInt(2,-1)==i;
                    String action=def.getString(1);
                    Button btn=button(def.getString(0),action,"new".equals(action)||"pdf".equals(action));
                    if(segmented){
                        surface(btn,active?tint:sheet,active?accent:sheet);
                        btn.setTextColor(active?accent:muted);
                    }
                    btn.setSelected(active);part(row,btn);
                }
                add(row);break;
            }
            case "date": {
                LinearLayout row=stack(true);
                Button prev=button("‹","prev",false), next=button("›","next",false);
                prev.setContentDescription("Período anterior"); next.setContentDescription("Próximo período");
                Button date=button(key,"",false);
                String value=x.getString(2);
                day=value;
                surface(date,paper,paper);date.setTextSize(16);date.setContentDescription(key+". Abrir calendário");
                prev.setTextSize(22);next.setTextSize(22);
                prev.setTextColor(accent);next.setTextColor(accent);
                date.setOnClickListener(v -> dayPicker(value,s -> a.press("date:"+s)));
                row.addView(prev,dp(48),WRAP); part(row,date); row.addView(next,dp(48),WRAP);add(row);break;
            }
            case "input": input(key,x.getString(2),x.getString(3),x.getString(4));break;
            case "planDays": {
                JSONArray days=x.getJSONArray(1);
                LinearLayout row=stack(true);
                for(int i=0;i<days.length();i++){
                    if(i==4){add(row);row=stack(true);}
                    JSONArray day=days.getJSONArray(i);
                    CheckBox option=new CheckBox(a);
                    option.setButtonDrawable((android.graphics.drawable.Drawable)null);
                    option.setText(day.getString(1));
                    option.setGravity(Gravity.CENTER);
                    option.setMinHeight(dp(48));
                    option.setTextSize(14);
                    option.setPadding(0,dp(4),0,dp(4));
                    option.setChecked(day.getBoolean(2));
                    Runnable paint=()->{
                        boolean active=option.isChecked();
                        option.setTextColor(active?accent:muted);
                        surface(option,active?tint:buttonFill,active?accent:edge);
                    };
                    paint.run();
                    option.setOnCheckedChangeListener((b,on)->{paint.run();a.measureLater();});
                    fields.put(day.getString(0),option);
                    part(row,option);
                }
                add(row);break;
            }
            case "check": {
                CheckBox c=new CheckBox(a);c.setChecked(x.getBoolean(3));c.setText(x.getString(2));
                if(capacity!=null)c.setOnCheckedChangeListener((b,on)->a.measureLater());
                c.setButtonTintList(ColorStateList.valueOf(accent));c.setTextSize(16);c.setTextColor(ink);c.setMinHeight(dp(48));fields.put(key,c);add(c);break;
            }
            case "select": {
                TextView name=label(x.getString(2),15,true);body.addView(name);
                JSONArray items=x.getJSONArray(3);
                List<String> choices=new ArrayList<>();
                for (int i=0;i<items.length();i++) choices.add(items.getString(i));
                Spinner picker=new Spinner(a);
                picker.setId(View.generateViewId());name.setLabelFor(picker.getId());
                ArrayAdapter<String> adapter=new ArrayAdapter<>(a,android.R.layout.simple_spinner_item,choices);
                adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                picker.setAdapter(adapter);picker.setSelection(x.getInt(4));picker.setMinimumHeight(dp(48));
                fields.put(key,picker);add(picker);break;
            }
            case "capacity": {
                maximum=x.getInt(1);capacity=heading("Calculando…",20);add(capacity);
                bars.put("",bar(0,maximum,accent));break;
            }
            case "quota": {
                EditText e=input(key,x.getString(2),x.getString(3),"duration");
                bars.put(key,bar(x.getInt(3),maximum,color(x.getString(5))));
                TextView info=label("",14,false);details.put(key,info);body.addView(info);
                e.addTextChangedListener(new TextWatcher(){
                    public void onTextChanged(CharSequence s,int p,int b,int c) {}
                    public void beforeTextChanged(CharSequence s,int p,int b,int c) {}
                    public void afterTextChanged(Editable text) { a.measureLater(); }
                });break;
            }
            default: throw new JSONException("Controle inválido");
        }
    }
    void build(JSONObject screen) throws JSONException {
        draft=screen.getBoolean("draft");
        header=stack(true);
        header.setPadding(dp(14),dp(5),dp(14),dp(5));
        if (screen.getBoolean("back")) {
            Button back=button("‹","back",false);back.setTextSize(22);back.setContentDescription("Voltar");
            header.addView(back,dp(48),WRAP);
        } else {
            ImageView symbol=new ImageView(a);
            symbol.setImageDrawable(new Emblem(5,accent,dp(32)));
            symbol.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            header.addView(symbol,dp(32),dp(32));
        }
        TextView title=pageTitle(screen.getString("title"));
        part(header,title);root.addView(header,MATCH,WRAP);
        View rule=new View(a);rule.setBackgroundColor(edge);root.addView(rule,MATCH,dp(1));
        JSONArray nodes=screen.getJSONArray("items");
        String condition="";
        for(int i=0;i<nodes.length();i++){
            JSONArray item=nodes.getJSONArray(i);
            if("when".equals(item.getString(0))){condition=item.getString(1);continue;}
            int first=body.getChildCount();
            node(item);
            if(!condition.isEmpty()){
                for(int j=first;j<body.getChildCount();j++)conditional.put(body.getChildAt(j),condition);
            }
        }
        if(weeklyTotal!=null)setupFrequency();
        root.addView(scroll,new LinearLayout.LayoutParams(MATCH,0,1));
        LinearLayout nav=stack(true);nav.setPadding(dp(4),dp(4),dp(4),dp(4));nav.setBackgroundColor(0xff141415);
        JSONArray tabs=screen.getJSONArray("tabs");
        if(formButtons){
            part(nav,button("Cancelar","back",false));
            part(nav,button("Salvar","save",true));
        }else for(int i=0;i<tabs.length();i++){
            boolean active=screen.getInt("tab")==i;
            Button b=button(tabs.getString(i),"tab:"+i,false);
            b.setSelected(active);b.setTextSize(12);b.setPadding(0,dp(7),0,dp(6));
            int fg=active?accent:muted, fill=active?tint:0xff141415;
            b.setTextColor(fg);surface(b,fill,fill);
            b.setCompoundDrawables(null,new Emblem(i,fg,dp(22)),null,null);
            b.setCompoundDrawablePadding(dp(3));
            part(nav,b);
        }
        root.addView(nav,MATCH,WRAP);
        original=values().toString();
    }
    JSONObject values() {
        JSONObject obj=new JSONObject();
        for(Map.Entry<String,View> item:fields.entrySet()) {
            View v=item.getValue();
            try {
                if (v instanceof Spinner) obj.put(item.getKey(),((Spinner)v).getSelectedItemPosition());
                else if (v instanceof CheckBox) obj.put(item.getKey(),((CheckBox)v).isChecked());
                else obj.put(item.getKey(),((EditText)v).getText().toString());
            } catch (JSONException impossible) { throw new IllegalStateException(impossible); }
        }
        return obj;
    }
    boolean changed() { return !values().toString().equals(original); }
    void measure(JSONObject result) {
        JSONObject values=result.optJSONObject("measure");
        if (values == null) return;
        capacity.setText(result.optString("info"));capacity.setTextColor(result.optBoolean("valid")?accent:danger);
        if(saveQuota!=null){
            saveQuota.setEnabled(result.optBoolean("valid"));
            saveQuota.setAlpha(saveQuota.isEnabled()?1f:.5f);
        }
        bars.get("").setProgress(result.optInt("sum"));
        for(String key:details.keySet()){
            JSONArray info=values.optJSONArray(key);
            if (info!=null) { bars.get(key).setProgress(info.optInt(0));details.get(key).setText(info.optString(1)); }
        }
    }
}
