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
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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
    private final List<String> nodes=new ArrayList<>();
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic write;
    private TextView state,summary,nodeList,heading,settingsInfo;
    private Button connect,nodesTab,settingsTab;
    private final Button[] settingButtons=new Button[7];
    private final int[] settingValues=new int[7];
    private ScrollView nodeScroll,settingsScroll;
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
        nodesTab.setOnClickListener(v->showTab(false));
        tabs.addView(nodesTab,new LinearLayout.LayoutParams(0,-2,1));
        settingsTab=new Button(this);
        settingsTab.setText("Settings");
        settingsTab.setOnClickListener(v->showTab(true));
        tabs.addView(settingsTab,new LinearLayout.LayoutParams(0,-2,1));
        layout.addView(tabs);
        heading=text("UNVERIFIED NODES",17,Color.rgb(170,243,195));
        layout.addView(heading);
        nodeList=text("No nodes yet",16,Color.WHITE);
        nodeScroll=new ScrollView(this);
        nodeScroll.addView(nodeList);
        layout.addView(nodeScroll,new LinearLayout.LayoutParams(-1,0,1));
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
        TextView note=text("Public-channel reports can be forged. Bearings use the Heltec's GPS fix.",12,Color.LTGRAY);
        layout.addView(note);
        setContentView(layout);
        showTab(false);
        updateSettingsUi();
    }
    private TextView text(String value,int sp,int color){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(sp);t.setTextColor(color);t.setPadding(0,8,0,14);return t;
    }
    private void showTab(boolean settings){
        heading.setVisibility(settings?View.GONE:View.VISIBLE);
        nodeScroll.setVisibility(settings?View.GONE:View.VISIBLE);
        settingsScroll.setVisibility(settings?View.VISIBLE:View.GONE);
        nodesTab.setEnabled(settings);
        settingsTab.setEnabled(!settings);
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
            if(line.startsWith("S|1|") || line.startsWith("S|2|")){
                String[] fields=line.split("\\|",-1);
                pendingVersion=fields[1].equals("2")?2:1;
                if(fields.length!=(pendingVersion==2?15:8)){pendingSummary=null;continue;}
                try {
                    pendingCount=Integer.parseInt(fields[2]);
                    if(pendingVersion==2){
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
                if(pendingSummary!=null && f.length==8)nodes.add(f[2]+"  ·  "+f[6]+"  ·  "+f[7]+"\n"+f[3]+"  ·  "+f[4]+" dBm  ·  "+f[5]+"s ago");
            }else if(line.equals("E")){
                if(pendingSummary!=null && nodes.size()==pendingCount){
                    String display=nodes.isEmpty()?"No nodes heard yet":String.join("\n\n",nodes);
                    String completeSummary=pendingSummary;
                    int version=pendingVersion;
                    int[] values=pendingSettings;
                    boolean saved=pendingSaved;
                    runOnUiThread(()->{
                        summary.setText(completeSummary);
                        nodeList.setText(display);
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
