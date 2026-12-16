package com.meshfinder.app;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class MainActivity extends Activity {
    private static final UUID SERVICE=UUID.fromString("d8681c80-6c36-4ee7-861f-6a1243242910");
    private static final UUID TX=UUID.fromString("d8681c81-6c36-4ee7-861f-6a1243242910");
    private static final UUID RX=UUID.fromString("d8681c82-6c36-4ee7-861f-6a1243242910");
    private static final UUID CCCD=UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final char[] SETTING_KEYS={'P','U','R','E','S','L','G'};
    private static final String[] SETTING_NAMES={"Privacy","Units","Radio","Node expiry","Screen timeout","Brightness","GPS power"};
    private static final String[] EXPIRY_VALUES={"10 min","30 min","60 min","5 min"};
    private static final String[] SCREEN_VALUES={"60 sec","120 sec","Always on","30 sec"};
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final StringBuilder incoming=new StringBuilder();
    private final List<NodeReading> nodes=new ArrayList<>();
    private final List<NodeReading> visibleNodes=new ArrayList<>();
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic write;
    private TextView state,summary,nodeList,heading,settingsInfo,radarDetails;
    private Button connect,nodesTab,radarTab,settingsTab;
    private Button trackButton,navigateButton;
    private final Button[] settingButtons=new Button[7];
    private final int[] settingValues=new int[7];
    private ScrollView nodeScroll,settingsScroll;
    private LinearLayout radarPanel;
    private Spinner radarPicker;
    private RadarView radarView;
    private String selectedNodeId="";
    private boolean updatingRadarPicker=false;
    private final Set<String> trackedNodes=new HashSet<>();
    private final Map<String,List<double[]>> tracks=new HashMap<>();
    private int protocolVersion=0;
    private boolean settingsSaved=true;
    private char pendingSetting=0;
    private int pendingSettingValue=-1;
    private boolean gattWriteInProgress=false;
    private boolean scanning=false;
    private volatile boolean connected=false;
    private String pendingSummary=null;
    private int pendingCount=-1;
    private int pendingVersion=0;
    private int[] pendingSettings=null;
    private boolean pendingSaved=true;

    private static final class NodeReading {
        final String id,label,preset,type,range,fullName;
        final int index,rssi,age,hardware,role,battery,positionAge,hops;
        final double latitude,longitude;
        final int altitude;
        final float voltage,channelUse,airUse,temperature,humidity,pressure,snr;
        NodeReading(String[] f){
            index=Integer.parseInt(f[1]);
            label=f[2]; preset=f[3]; rssi=Integer.parseInt(f[4]);
            age=Integer.parseInt(f[5]); type=f[6]; range=f[7];
            id=f.length>=9 && f[8].matches("[0-9a-fA-F]{8}") ? f[8].toLowerCase(Locale.ROOT) : "";
            if(f.length==25){
                latitude=f[9].isEmpty()?Double.NaN:Double.parseDouble(f[9]);
                longitude=f[10].isEmpty()?Double.NaN:Double.parseDouble(f[10]);
                fullName=f[11]; hardware=Integer.parseInt(f[12]); role=Integer.parseInt(f[13]);
                battery=Integer.parseInt(f[14]); voltage=metricValue(f[15]);
                channelUse=metricValue(f[16]); airUse=metricValue(f[17]);
                temperature=metricValue(f[18]); humidity=metricValue(f[19]);
                pressure=metricValue(f[20]);
                altitude=f[21].isEmpty()?Integer.MIN_VALUE:Integer.parseInt(f[21]);
                positionAge=Integer.parseInt(f[22]);
                snr=metricValue(f[23]);hops=Integer.parseInt(f[24]);
            }else{
                latitude=Double.NaN;longitude=Double.NaN;fullName="";
                hardware=-1;role=-1;battery=-1;voltage=Float.NaN;
                channelUse=Float.NaN;airUse=Float.NaN;temperature=Float.NaN;
                humidity=Float.NaN;pressure=Float.NaN;altitude=Integer.MIN_VALUE;
                positionAge=-1;snr=Float.NaN;hops=-1;
            }
        }
        String key(){return id.isEmpty()?"legacy:"+index+":"+label:id;}
        String title(){return label+(id.isEmpty()?"  #"+(index+1):"  !"+id);}
        Integer bearing(){
            if(range.length()<6 || !range.substring(0,3).matches("[0-9]{3}") ||
                range.charAt(3)!=' ' || !range.contains("  "))return null;
            int degrees=Integer.parseInt(range.substring(0,3));
            return degrees<=359?degrees:null;
        }
        String display(){return title()+"  ·  "+type+"  ·  "+range+"\n"+
            preset+"  ·  "+rssi+" dBm  ·  "+age+"s ago";}
        boolean hasPosition(){return positionAge>=0 && Double.isFinite(latitude) && Double.isFinite(longitude) &&
            Math.abs(latitude)<=90 && Math.abs(longitude)<=180;}
    }
    private static float metricValue(String value){
        return value.equalsIgnoreCase("nan") || value.equalsIgnoreCase("-nan") ? Float.NaN : Float.parseFloat(value);
    }

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout layout=new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(24,28,24,20);
        layout.setBackgroundColor(Color.rgb(12,21,25));
        layout.setOnApplyWindowInsetsListener((view,insets)->{
            layout.setPadding(24,28,24,20+insets.getSystemWindowInsetBottom());
            return insets;
        });
        TextView title=text("Mesh Finder",28,Color.WHITE);
        layout.addView(title);
        state=text("Disconnected",14,Color.rgb(170,243,195));
        layout.addView(state);
        connect=new Button(this);
        connect.setText("Find Mesh Finder");
        connect.setOnClickListener(v->{if(connected) disconnect(); else requestScan();});
        layout.addView(connect);
        summary=text("Tap Find Mesh Finder. Enter the code shown on the Heltec OLED when Android asks. If Bluetooth was stopped, start it with PRG.",16,Color.WHITE);
        layout.addView(summary);
        LinearLayout tabs=new LinearLayout(this);
        nodesTab=new Button(this);
        nodesTab.setText("Nodes");
        nodesTab.setOnClickListener(v->showTab(0));
        tabs.addView(nodesTab,new LinearLayout.LayoutParams(0,-2,1));
        radarTab=new Button(this);
        radarTab.setText("Radar");
        radarTab.setOnClickListener(v->showTab(1));
        tabs.addView(radarTab,new LinearLayout.LayoutParams(0,-2,1));
        settingsTab=new Button(this);
        settingsTab.setText("Settings");
        settingsTab.setOnClickListener(v->showTab(2));
        tabs.addView(settingsTab,new LinearLayout.LayoutParams(0,-2,1));
        layout.addView(tabs);
        heading=text("UNVERIFIED NODES",17,Color.rgb(170,243,195));
        layout.addView(heading);
        nodeList=text("No nodes yet",16,Color.WHITE);
        nodeScroll=new ScrollView(this);
        nodeScroll.addView(nodeList);
        layout.addView(nodeScroll,new LinearLayout.LayoutParams(-1,0,1));
        radarPanel=new LinearLayout(this);
        radarPanel.setOrientation(LinearLayout.VERTICAL);
        TextView radarHeading=text("SELECT A NODE",17,Color.rgb(170,243,195));
        radarPanel.addView(radarHeading);
        radarPicker=new Spinner(this);
        radarPicker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            @Override public void onItemSelected(android.widget.AdapterView<?> parent,View view,int position,long itemId){
                if(updatingRadarPicker)return;
                selectedNodeId=position>0 && position<=visibleNodes.size()?visibleNodes.get(position-1).key():"";
                updateRadar();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent){if(!updatingRadarPicker){selectedNodeId="";updateRadar();}}
        });
        radarPanel.addView(radarPicker);
        radarView=new RadarView(this);
        radarPanel.addView(radarView,new LinearLayout.LayoutParams(-1,0,1));
        ScrollView radarScroll=new ScrollView(this);
        LinearLayout radarInfoPanel=new LinearLayout(this);
        radarInfoPanel.setOrientation(LinearLayout.VERTICAL);
        radarDetails=text("Choose a node to see its reported bearing.",15,Color.WHITE);
        radarInfoPanel.addView(radarDetails);
        trackButton=new Button(this);
        trackButton.setText("Track position updates");
        trackButton.setOnClickListener(v->toggleTracking());
        radarInfoPanel.addView(trackButton);
        navigateButton=new Button(this);
        navigateButton.setText("Navigate to reported position");
        navigateButton.setOnClickListener(v->navigateToSelected());
        radarInfoPanel.addView(navigateButton);
        radarScroll.addView(radarInfoPanel);
        radarPanel.addView(radarScroll,new LinearLayout.LayoutParams(-1,0,1));
        layout.addView(radarPanel,new LinearLayout.LayoutParams(-1,0,1));
        settingsScroll=new ScrollView(this);
        LinearLayout settingsPanel=new LinearLayout(this);
        settingsPanel.setOrientation(LinearLayout.VERTICAL);
        settingsInfo=text("Connect to the Heltec to adjust its settings.",14,Color.rgb(170,243,195));
        settingsPanel.addView(settingsInfo);
        for(int i=0;i<settingButtons.length;i++){
            final int index=i;
            Button button=new Button(this);
            button.setOnClickListener(v->changeSetting(index));
            settingButtons[i]=button;
            settingsPanel.addView(button);
        }
        settingsScroll.addView(settingsPanel);
        layout.addView(settingsScroll,new LinearLayout.LayoutParams(-1,0,1));
        TextView note=text("Reported positions are unverified. Signal strength is not a direction.",12,Color.LTGRAY);
        layout.addView(note);
        setContentView(layout);
        refreshRadarPicker();
        showTab(0);
        updateSettingsUi();
    }
    private TextView text(String value,int sp,int color){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(sp);t.setTextColor(color);t.setPadding(0,8,0,14);return t;
    }
    private void showTab(int tab){
        heading.setVisibility(tab==0?View.VISIBLE:View.GONE);
        nodeScroll.setVisibility(tab==0?View.VISIBLE:View.GONE);
        radarPanel.setVisibility(tab==1?View.VISIBLE:View.GONE);
        settingsScroll.setVisibility(tab==2?View.VISIBLE:View.GONE);
        nodesTab.setEnabled(tab!=0);
        radarTab.setEnabled(tab!=1);
        settingsTab.setEnabled(tab!=2);
    }
    private void refreshRadarPicker(){
        List<String> choices=new ArrayList<>();
        choices.add("Choose a node");
        int selected=0;
        for(int i=0;i<visibleNodes.size();i++){
            NodeReading node=visibleNodes.get(i);
            choices.add(node.title());
            if(!selectedNodeId.isEmpty() && selectedNodeId.equals(node.key()))selected=i+1;
        }
        if(selected==0)selectedNodeId="";
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,choices);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        updatingRadarPicker=true;
        radarPicker.setAdapter(adapter);
        radarPicker.setSelection(selected);
        updatingRadarPicker=false;
        updateRadar();
    }
    private void updateRadar(){
        NodeReading target=selectedNode();
        if(target==null){
            radarView.setTarget(null,null);
            radarDetails.setText(visibleNodes.isEmpty()?"No nodes heard yet.":"Choose a node to see its reported bearing.");
            trackButton.setEnabled(false);
            navigateButton.setEnabled(false);
            return;
        }
        Integer bearing=target.bearing();
        radarView.setTarget(target.label,bearing);
        StringBuilder info=new StringBuilder();
        info.append(target.fullName.isEmpty()?target.title():target.fullName+" ("+target.title()+")");
        info.append("\nNode ID: ").append(target.id.isEmpty()?"Hidden or unavailable":"!"+target.id);
        if(target.id.isEmpty())info.append("\nStable selection and tracking require v1.4 firmware with Privacy off.");
        info.append("\nLast packet: ").append(target.type).append(" · ").append(target.age).append("s ago");
        info.append("\nRadio: ").append(target.preset).append(" · ").append(target.rssi).append(" dBm");
        if(Float.isFinite(target.snr))info.append(" · ").append(String.format(Locale.US,"%.1f",target.snr)).append(" dB SNR");
        if(target.hops>=0)info.append(" · ").append(target.hops).append(target.hops==1?" hop":" hops");
        info.append(" (last received frame)");
        if(target.hardware>=0)info.append("\nHardware: ").append(hardwareName(target.hardware));
        if(target.role>=0)info.append("\nRole: ").append(roleName(target.role));
        if(target.battery>=0)info.append("\nBattery: ").append(target.battery>100?"External power":target.battery+"%");
        metric(info,"Voltage",target.voltage," V");
        metric(info,"Channel use",target.channelUse,"%");
        metric(info,"TX airtime",target.airUse,"%");
        metric(info,"Temperature",target.temperature," °C");
        metric(info,"Humidity",target.humidity,"%");
        metric(info,"Pressure",target.pressure," hPa");
        if(target.hasPosition()){
            info.append("\nReported position: ").append(String.format(Locale.US,"%.5f, %.5f",target.latitude,target.longitude));
            if(target.altitude!=Integer.MIN_VALUE)info.append(" · ").append(target.altitude).append(" m altitude");
            info.append("\nPosition age: ").append(target.positionAge).append("s");
        }else info.append("\nNo reported position available");
        if(bearing!=null)info.append("\nFrom Heltec: ").append(target.range).append(" · ").append(bearing).append("° true");
        else info.append("\nBearing requires a fresh GPS fix on the Heltec and a reported node position.");
        List<double[]> points=tracks.get(target.key());
        if(points!=null && !points.isEmpty()){
            info.append("\nTracked position changes: ").append(points.size());
            for(int i=Math.max(0,points.size()-5);i<points.size();i++){
                double[] point=points.get(i);
                info.append("\n  ").append(String.format(Locale.US,"%.5f, %.5f",point[0],point[1]));
            }
        }
        info.append("\nDiagram is north-up and not to scale. Positions can be inaccurate or spoofed.");
        radarDetails.setText(info);
        trackButton.setEnabled(!target.id.isEmpty());
        trackButton.setText(trackedNodes.contains(target.key())?"Stop tracking":"Track position updates");
        navigateButton.setEnabled(target.hasPosition());
    }
    private NodeReading selectedNode(){
        for(NodeReading node:visibleNodes)if(!selectedNodeId.isEmpty() && selectedNodeId.equals(node.key()))return node;
        return null;
    }
    private static void metric(StringBuilder text,String name,float value,String unit){
        if(Float.isFinite(value))text.append("\n").append(name).append(": ").append(String.format(Locale.US,"%.1f",value)).append(unit);
    }
    private static String hardwareName(int model){
        switch(model){
            case 5:return "Heltec V2.0";
            case 10:return "Heltec V2.1";
            case 43:return "Heltec V3";
            default:return "Model "+model;
        }
    }
    private static String roleName(int role){
        String[] names={"Client","Client Mute","Router","Router Client (legacy)","Repeater (legacy)",
            "Tracker","Sensor","TAK","Client Hidden","Lost and Found","TAK Tracker","Router Late","Client Base"};
        return role>=0 && role<names.length?names[role]:"Role "+role;
    }
    private void toggleTracking(){
        NodeReading target=selectedNode();
        if(target==null || target.id.isEmpty())return;
        if(!trackedNodes.remove(target.key()))trackedNodes.add(target.key());
        recordTrack(target);
        updateRadar();
    }
    private void recordTrack(NodeReading target){
        if(!trackedNodes.contains(target.key()) || !target.hasPosition())return;
        List<double[]> points=tracks.computeIfAbsent(target.key(),key->new ArrayList<>());
        if(!points.isEmpty()){
            double[] last=points.get(points.size()-1);
            if(last[0]==target.latitude && last[1]==target.longitude)return;
        }
        points.add(new double[]{target.latitude,target.longitude});
        if(points.size()>100)points.remove(0);
    }
    private void navigateToSelected(){
        NodeReading target=selectedNode();
        if(target==null || !target.hasPosition())return;
        String coordinates=String.format(Locale.US,"%.7f,%.7f",target.latitude,target.longitude);
        try{
            startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("google.navigation:q="+coordinates)));
        }catch(android.content.ActivityNotFoundException unavailable){
            try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("geo:0,0?q="+coordinates)));}
            catch(android.content.ActivityNotFoundException ignored){state.setText("Install a maps app for navigation.");}
        }
    }
    private String settingText(int index,int value){
        switch(index){
            case 0: return value==1?"On · hide names and bearings":"Off · show names and bearings";
            case 1: return value==1?"Metric":"US";
            case 2: return value==1?"LongFast only":"Cycle presets";
            case 3: return EXPIRY_VALUES[value];
            case 4: return SCREEN_VALUES[value];
            case 5: return value==1?"Dim":"Normal";
            default: return value==1?"On":"Off";
        }
    }
    private void updateSettingsUi(){
        settingsInfo.setText(!connected?"Connect to the Heltec to adjust its settings.":
            protocolVersion<2?"This Heltec firmware supports viewing only. Install the settings firmware to edit values.":
            !settingsSaved?"Heltec could not save settings. Changes may reset after reboot.":
            pendingSetting!=0?"Applying change on the Heltec…":"Tap a setting to change it. Values are saved on the Heltec.");
        boolean enabled=connected && protocolVersion>=2 && pendingSetting==0 && !gattWriteInProgress;
        for(int i=0;i<settingButtons.length;i++){
            settingButtons[i].setText(SETTING_NAMES[i]+"  ·  "+
                (protocolVersion>=2?settingText(i,settingValues[i]):"Unavailable"));
            settingButtons[i].setEnabled(enabled);
        }
    }
    private void changeSetting(int index){
        if(!connected || protocolVersion<2 || pendingSetting!=0 || gattWriteInProgress)return;
        int next=(settingValues[index]+1)%((index==3 || index==4)?4:2);
        char field=SETTING_KEYS[index];
        writeValue("C|2|"+field+"|"+next+"\n",field,next);
    }
    private void writeValue(String value,char field,int target){
        if(!connected || gatt==null || write==null || gattWriteInProgress || !has(Manifest.permission.BLUETOOTH_CONNECT))return;
        byte[] bytes=value.getBytes(StandardCharsets.US_ASCII);
        gattWriteInProgress=true;
        pendingSetting=field;
        pendingSettingValue=target;
        int result;
        if(Build.VERSION.SDK_INT>=33)result=gatt.writeCharacteristic(write,bytes,BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
        else {write.setValue(bytes);result=gatt.writeCharacteristic(write)?0:-1;}
        if(result!=0){
            gattWriteInProgress=false;
            pendingSetting=0;
            state.setText("Bluetooth write failed ("+result+")");
        }else if(field!=0){
            state.setText("Applying "+SETTING_NAMES[new String(SETTING_KEYS).indexOf(field)]+"…");
            handler.postDelayed(()->{
                if(pendingSetting==field && pendingSettingValue==target){
                    pendingSetting=0;
                    state.setText("No confirmation from Heltec. Check the setting and try again.");
                    updateSettingsUi();
                }
            },10000);
        }
        updateSettingsUi();
    }
    private void message(String value){runOnUiThread(()->state.setText(value));}
    private boolean has(String permission){return Build.VERSION.SDK_INT<31 || checkSelfPermission(permission)==PackageManager.PERMISSION_GRANTED;}
    private void requestScan(){
        if(scanning || connected)return;
        if(Build.VERSION.SDK_INT>=31 && (!has(Manifest.permission.BLUETOOTH_SCAN)||!has(Manifest.permission.BLUETOOTH_CONNECT))){
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT},1);return;
        }
        if(Build.VERSION.SDK_INT<31 && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION},1);return;
        }
        BluetoothManager manager=getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter=manager.getAdapter();
        if(adapter==null || !adapter.isEnabled()){message("Turn on Bluetooth on your phone");return;}
        scanner=adapter.getBluetoothLeScanner();
        if(scanner==null){message("Bluetooth scanner unavailable");return;}
        ScanFilter filter=new ScanFilter.Builder().setServiceUuid(new ParcelUuid(SERVICE)).build();
        scanner.startScan(Collections.singletonList(filter),new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),scanCallback);
        scanning=true;
        message("Searching for Mesh Finder…");
        handler.postDelayed(()->{if(scanning){stopScan();message("No device found. Start Bluetooth on the Heltec and try again.");}},15000);
    }
    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(requestCode,permissions,grants);
        if(requestCode==1){
            if(grants.length==0){message("Nearby devices permission is needed");return;}
            for(int g:grants)if(g!=PackageManager.PERMISSION_GRANTED){message("Nearby devices permission is needed");return;}
            requestScan();
        }
    }
    private void stopScan(){
        if(scanning && scanner!=null && has(Manifest.permission.BLUETOOTH_SCAN))scanner.stopScan(scanCallback);
        scanning=false;
    }
    private final ScanCallback scanCallback=new ScanCallback(){
        @Override public void onScanResult(int callbackType,ScanResult result){
            stopScan();
            message("Connecting…");
            if(has(Manifest.permission.BLUETOOTH_CONNECT))gatt=result.getDevice().connectGatt(MainActivity.this,false,gattCallback,BluetoothDevice.TRANSPORT_LE);
        }
        @Override public void onScanFailed(int errorCode){scanning=false;message("Bluetooth scan error "+errorCode);}
    };
    private final BluetoothGattCallback gattCallback=new BluetoothGattCallback(){
        @Override public void onConnectionStateChange(BluetoothGatt connection,int code,int newState){
            if(code==BluetoothGatt.GATT_SUCCESS && newState==BluetoothProfile.STATE_CONNECTED){
                connected=true;
                synchronized(MainActivity.this){incoming.setLength(0);nodes.clear();pendingSummary=null;pendingCount=-1;pendingVersion=0;pendingSettings=null;}
                message("Discovering service…");
                if(has(Manifest.permission.BLUETOOTH_CONNECT))connection.discoverServices();
                runOnUiThread(()->{connect.setText("Disconnect");protocolVersion=0;updateSettingsUi();});
            }else{
                connected=false;write=null;
                synchronized(MainActivity.this){incoming.setLength(0);nodes.clear();pendingSummary=null;pendingCount=-1;pendingVersion=0;pendingSettings=null;}
                message("Disconnected"+(code==0?"":" ("+code+")")+" · last readings shown");
                runOnUiThread(()->{connect.setText("Find Mesh Finder");protocolVersion=0;pendingSetting=0;gattWriteInProgress=false;updateSettingsUi();});
                connection.close();
                if(gatt==connection)gatt=null;
            }
        }
        @Override public void onServicesDiscovered(BluetoothGatt connection,int code){
            BluetoothGattService service=connection.getService(SERVICE);
            if(code!=0||service==null){message("Mesh Finder service unavailable");return;}
            BluetoothGattCharacteristic tx=service.getCharacteristic(TX);
            write=service.getCharacteristic(RX);
            if(tx==null||write==null){message("Firmware protocol mismatch");return;}
            connection.setCharacteristicNotification(tx,true);
            BluetoothGattDescriptor descriptor=tx.getDescriptor(CCCD);
            if(descriptor==null){message("Notification setup failed");return;}
            if(Build.VERSION.SDK_INT>=33)connection.writeDescriptor(descriptor,BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
            else {descriptor.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);connection.writeDescriptor(descriptor);}
        }
        @Override public void onDescriptorWrite(BluetoothGatt connection,BluetoothGattDescriptor descriptor,int code){
            if(code!=0){message("Notification setup error "+code);return;}
            message("Enter the Heltec passkey when prompted…");
            runOnUiThread(()->writeValue("?",'\0',-1));
        }
        @Override public void onCharacteristicWrite(BluetoothGatt connection,BluetoothGattCharacteristic characteristic,int code){
            runOnUiThread(()->{
                gattWriteInProgress=false;
                if(code!=0){pendingSetting=0;state.setText("Pairing or write error "+code);}
                else if(pendingSetting==0)state.setText("Connected. Waiting for node updates…");
                else state.setText("Waiting for Heltec to confirm…");
                updateSettingsUi();
            });
        }
        @Override public void onCharacteristicChanged(BluetoothGatt connection,BluetoothGattCharacteristic characteristic,byte[] value){receive(value);}
        @Override public void onCharacteristicChanged(BluetoothGatt connection,BluetoothGattCharacteristic characteristic){
            if(Build.VERSION.SDK_INT<33)receive(characteristic.getValue());
        }
    };
    private synchronized void receive(byte[] value){
        if(value==null)return;
        incoming.append(new String(value,StandardCharsets.UTF_8));
        if(incoming.length()>4096){incoming.setLength(0);return;}
        int end;
        while((end=incoming.indexOf("\n"))>=0){
            String line=incoming.substring(0,end);
            incoming.delete(0,end+1);
            if(line.startsWith("S|1|") || line.startsWith("S|2|") || line.startsWith("S|3|")){
                String[] fields=line.split("\\|",-1);
                pendingVersion=Integer.parseInt(fields[1]);
                if(fields.length!=(pendingVersion>=2?15:8)){pendingSummary=null;continue;}
                try {
                    pendingCount=Integer.parseInt(fields[2]);
                    if(pendingVersion>=2){
                        int[] values=new int[7];
                        int[] columns={7,9,8,10,11,12,13};
                        for(int i=0;i<values.length;i++){
                            values[i]=Integer.parseInt(fields[columns[i]]);
                            if(values[i]<0 || values[i]>((i==3 || i==4)?3:1))throw new NumberFormatException();
                        }
                        pendingSettings=values;
                        if(!fields[14].equals("0") && !fields[14].equals("1"))throw new NumberFormatException();
                        pendingSaved=fields[14].equals("1");
                    }else pendingSettings=null;
                }catch(NumberFormatException ignored){pendingCount=-1;}
                if(pendingCount<0 || pendingCount>20){pendingSummary=null;continue;}
                nodes.clear();
                pendingSummary="Nodes "+fields[2]+"   Frames "+fields[3]+"\nGPS "+fields[4]+"   Battery "+(fields[5].equals("0")?"—":fields[5]+" mV")+"\nPreset "+fields[6]+(fields[7].equals("1")?"   Privacy on":"   Privacy off");
            }else if(line.startsWith("N|")){
                String[] f=line.split("\\|",-1);
                if(pendingSummary!=null && (f.length==8 || f.length==9 || f.length==25)){
                    try {
                        NodeReading reading=new NodeReading(f);
                        if(reading.index==nodes.size() && reading.age>=0 && reading.rssi<=0 && reading.rssi>=-180)
                            nodes.add(reading);
                    }catch(NumberFormatException ignored){}
                }
            }else if(line.equals("E")){
                if(pendingSummary!=null && nodes.size()==pendingCount){
                    List<NodeReading> completeNodes=new ArrayList<>(nodes);
                    String completeSummary=pendingSummary;
                    int version=pendingVersion;
                    int[] values=pendingSettings;
                    boolean saved=pendingSaved;
                    runOnUiThread(()->{
                        summary.setText(completeSummary);
                        visibleNodes.clear();
                        visibleNodes.addAll(completeNodes);
                        if(completeSummary.contains("Privacy on")){
                            trackedNodes.clear();
                            tracks.clear();
                        }else for(NodeReading node:visibleNodes)recordTrack(node);
                        List<String> lines=new ArrayList<>();
                        for(NodeReading node:visibleNodes)lines.add(node.display());
                        nodeList.setText(lines.isEmpty()?"No nodes heard yet":String.join("\n\n",lines));
                        refreshRadarPicker();
                        protocolVersion=version;
                        settingsSaved=saved;
                        if(values!=null){
                            System.arraycopy(values,0,settingValues,0,values.length);
                            int index=new String(SETTING_KEYS).indexOf(pendingSetting);
                            if(index>=0 && settingValues[index]==pendingSettingValue)pendingSetting=0;
                        }
                        if(pendingSetting==0)state.setText("Connected");
                        updateSettingsUi();
                    });
                }
                pendingSummary=null;
                pendingCount=-1;
                pendingVersion=0;
                pendingSettings=null;
            }
        }
    }
    private void disconnect(){stopScan();if(gatt!=null&&has(Manifest.permission.BLUETOOTH_CONNECT))gatt.disconnect();}
    @Override protected void onDestroy(){disconnect();super.onDestroy();}
}
