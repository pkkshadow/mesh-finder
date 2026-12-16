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
import android.view.Gravity;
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
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final StringBuilder incoming=new StringBuilder();
    private final List<String> nodes=new ArrayList<>();
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic write;
    private TextView state,summary,nodeList;
    private Button connect;
    private boolean scanning=false,connected=false;
    private String statusLine="Waiting for Mesh Finder";
    private String pendingSummary=null;
    private int pendingCount=-1;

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
        summary=text("Start Bluetooth from the Heltec menu, then tap Find Mesh Finder. Enter the code shown on its OLED when Android asks.",16,Color.WHITE);
        layout.addView(summary);
        TextView heading=text("UNVERIFIED NODES",17,Color.rgb(170,243,195));
        layout.addView(heading);
        nodeList=text("No nodes yet",16,Color.WHITE);
        ScrollView scroll=new ScrollView(this);
        scroll.addView(nodeList);
        layout.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        TextView note=text("Public-channel reports can be forged. Bearings use the Heltec's GPS fix.",12,Color.LTGRAY);
        layout.addView(note);
        setContentView(layout);
    }
    private TextView text(String value,int sp,int color){
        TextView t=new TextView(this);t.setText(value);t.setTextSize(sp);t.setTextColor(color);t.setPadding(0,8,0,14);return t;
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
                synchronized(MainActivity.this){incoming.setLength(0);nodes.clear();pendingSummary=null;pendingCount=-1;}
                message("Discovering service…");
                if(has(Manifest.permission.BLUETOOTH_CONNECT))connection.discoverServices();
                runOnUiThread(()->connect.setText("Disconnect"));
            }else{
                connected=false;write=null;
                synchronized(MainActivity.this){incoming.setLength(0);nodes.clear();pendingSummary=null;pendingCount=-1;}
                message("Disconnected"+(code==0?"":" ("+code+")")+" · last readings shown");
                runOnUiThread(()->connect.setText("Find Mesh Finder"));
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
            byte[] handshake="?".getBytes(StandardCharsets.UTF_8);
            if(Build.VERSION.SDK_INT>=33)connection.writeCharacteristic(write,handshake,BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
            else {write.setValue(handshake);connection.writeCharacteristic(write);}
        }
        @Override public void onCharacteristicWrite(BluetoothGatt connection,BluetoothGattCharacteristic characteristic,int code){
            if(code!=0)message("Pairing or write error "+code);
            else message("Connected. Waiting for node updates…");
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
            if(line.startsWith("S|1|")){
                String[] fields=line.split("\\|",-1);
                if(fields.length!=8)continue;
                try { pendingCount=Integer.parseInt(fields[2]); }
                catch(NumberFormatException ignored){pendingCount=-1;}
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
                    runOnUiThread(()->{summary.setText(completeSummary);nodeList.setText(display);state.setText("Connected");});
                }
                pendingSummary=null;
                pendingCount=-1;
            }
        }
    }
    private void disconnect(){stopScan();if(gatt!=null&&has(Manifest.permission.BLUETOOTH_CONNECT))gatt.disconnect();}
    @Override protected void onDestroy(){disconnect();super.onDestroy();}
}
