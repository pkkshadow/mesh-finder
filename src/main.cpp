#include <Arduino.h>
#include <Adafruit_SSD1306.h>
#include <TinyGPSPlus.h>
#include <WiFi.h>
#include <WebServer.h>
#include <Preferences.h>
#include <esp_timer.h>
#include "Receiver.h"
#include "Controls.h"
#include "WebPage.h"

namespace {
using namespace mf;
Receiver rx;
Controls ui;
Preferences prefs;
Adafruit_SSD1306 oled(128,64,&Wire,21);
TinyGPSPlus gps;
HardwareSerial uart(1);
WebServer web(80);
bool screenOK=false, storage=false, asleep=false, online=false;
uint32_t lastInput=0, lastPaint=0, lastSentence=0, lastBattery=0, apSince=0;
int millivolts=0;
char password[13]{};
constexpr uint32_t apLifetime=600000;
uint32_t uptime() { return uint32_t(esp_timer_get_time()/1000000); }
uint32_t activity[15]{}, baseline=0, minute=0;
void sampleActivity() {
    uint32_t current=uptime()/60;
    while (minute<current) {
        memmove(activity,activity+1,14*sizeof(uint32_t));
        activity[14]=0;
        baseline=rx.frames;
        ++minute;
    }
    activity[14]=rx.frames-baseline;
}
void battery() {
    digitalWrite(37,LOW);
    delay(10);
    unsigned sum=0;
    for (int i=0;i<16;i++) sum+=analogReadMilliVolts(1);
    digitalWrite(37,HIGH);
    int mv=int(sum*4.9*1.045/16);
    millivolts=mv>=2800 && mv<=4350 ? mv : 0;
    lastBattery=millis();
}
void gpsPower() {
    if (!ui.gps) {
        uart.end();
        pinMode(47,INPUT);
        pinMode(48,INPUT);
        digitalWrite(46,LOW);
    } else {
        digitalWrite(46,HIGH);
        uart.begin(9600,SERIAL_8N1,48,47);
    }
    lastSentence=0;
    gps=TinyGPSPlus();
}
bool live() { return ui.gps && lastSentence && millis()-lastSentence<5000; }
bool fix() { return live() && gps.location.isValid() && gps.location.age()<5000; }
int sats() {
    return live() && gps.satellites.isValid() && gps.satellites.age()<5000 ?
        int(gps.satellites.value()) : -1;
}
const char* gpsState() {
    if (!ui.gps) return "Off";
    if (!live()) return "No data";
    return fix()?"Fix":"Searching";
}
void nodeText(const Node& n, char (&label)[12], char (&range)[22]) {
    if (ui.masked) {
        strcpy(label,"Hidden");
        strcpy(range,n.positioned?"Privacy on":"No position");
        return;
    }
    if (n.name[0]) strcpy(label,n.name);
    else snprintf(label,sizeof label,"!%08lx",(unsigned long)n.id);
    if (!n.positioned) { strcpy(range,"No position"); return; }
    if (!fix()) { strcpy(range,"Waiting for GPS"); return; }
    double y=gps.location.lat(), x=gps.location.lng(), a=n.lat*1e-7, b=n.lon*1e-7;
    rangeText(range,sizeof range,TinyGPSPlus::distanceBetween(y,x,a,b),
              TinyGPSPlus::courseTo(y,x,a,b),ui.metric);
}
void api() {
    // All dynamic strings are fixed labels, formatted numbers or restricted callsigns.
    String json;
    json.reserve(4096);
    char buf[320];
    snprintf(buf,sizeof buf,
        "{\"gps\":\"%s\",\"sats\":%d,\"mv\":%d,\"uptime\":%lu,\"masked\":%s,"
        "\"mode\":\"%s\",\"preset\":\"%s\",\"frames\":%lu,\"positions\":%lu,"
        "\"ttl\":%d,\"history\":[",gpsState(),sats(),millivolts,(unsigned long)uptime(),
        ui.masked?"true":"false",ui.single?"Fixed":"Cycle",rx.error?"Offline":presets[rx.index].name,
        (unsigned long)rx.frames,(unsigned long)rx.positions,ttlMinutes[ui.expiry]);
    json+=buf;
    for (int i=0;i<15;i++) { if (i) json+=','; json+=activity[i]; }
    json+="],\"nodes\":[";
    for (int i=0;i<rx.store.count;i++) {
        const Node& n=rx.store.nodes[i];
        char label[12], range[22];
        nodeText(n,label,range);
        snprintf(buf,sizeof buf,
            "%s{\"label\":\"%s\",\"range\":\"%s\",\"age\":%lu,\"preset\":\"%s\",\"rssi\":%d,\"type\":\"%s\",\"posAge\":%ld}",
            i?",":"",label,range,(unsigned long)((millis()-n.heard)/1000),presets[n.preset].name,n.rssi,n.type(),
            n.positioned?long((millis()-n.positionTime)/1000):-1L);
        json+=buf;
    }
    json+="]}";
    web.sendHeader("Cache-Control","no-store");
    web.send(200,"application/json",json);
}
void stopWeb() {
    web.stop();
    WiFi.softAPdisconnect(true);
    WiFi.mode(WIFI_OFF);
    memset(password,0,sizeof password);
    online=false;
    if (ui.page==Access) ui.page=Overview;
}
void startWeb() {
    WiFi.mode(WIFI_AP);
    const char alphabet[]="ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    for (int i=0;i<12;i++) password[i]=alphabet[esp_random()&31];
    online=WiFi.softAP("MeshFinder",password,1,0,2);
    if (online) { web.begin(); apSince=millis(); }
    else { WiFi.mode(WIFI_OFF); memset(password,0,sizeof password); }
}

void press(uint32_t heldMs) {
    lastInput=millis();
    lastPaint=lastInput-1000;
    if (asleep) {
        asleep=false;
        if (screenOK) oled.ssd1306_command(SSD1306_DISPLAYON);
        return;
    }
    auto old=ui;
    if (ui.press(heldMs,rx.store.selected,rx.store.count)) {
        if (online) stopWeb();
        else if (ui.page==Access) startWeb();
    }
    if (ui.gps!=old.gps) gpsPower();
    if (screenOK && ui.dim!=old.dim) oled.dim(ui.dim);
    if (storage && ui.settings()!=old.settings())
        storage=prefs.putUInt("prefs",ui.settings())==4;
}
void button() {
    static bool raw=false, down=false;
    static uint32_t edge=0, began=0;
    uint32_t now=millis();
    bool level=digitalRead(0)==LOW;
    if (raw!=level) { raw=level; edge=now; }
    if (raw!=down && now-edge>=35) {
        down=raw;
        if (down) began=now;
        else press(now-began);
    }
    uint32_t limit=sleepSeconds[ui.timeout]*1000;
    if (limit && !asleep && !down && millis()-lastInput>=limit) {
        asleep=true;
        if (screenOK) oled.ssd1306_command(SSD1306_DISPLAYOFF);
    }
}
void row(int y,const char* fmt,...) {
    char line[22];
    va_list args;
    va_start(args,fmt);
    vsnprintf(line,sizeof line,fmt,args);
    va_end(args);
    oled.setCursor(1,y);
    oled.print(line);
}
void header(const char* title) {
    oled.fillRect(0,0,128,10,SSD1306_WHITE);
    oled.setTextColor(SSD1306_BLACK);
    row(1,"%s",title);
    oled.setTextColor(SSD1306_WHITE);
}
void paint() {
    if (!screenOK || asleep) return;
    oled.clearDisplay();
    const auto& s=rx.store;
    const char* preset=rx.error?"Offline":presets[rx.index].name;
    const char* hint="Tap next   Hold menu";
    switch (ui.page) {
    case Overview:
        header("MESH FINDER      V3");
        row(13,"%s / %s",ui.single?"Fixed":"Cycle",preset);
        row(23,"%d %s  GPS %s",s.count,s.count==1?"node":"nodes",gpsState());
        if (millivolts) row(33,"%.2f V  %s",millivolts/1000.0,millivolts<3500?"LOW":"");
        else row(33,"Battery unavailable");
        row(43,"%s  %s",ui.masked?"Private":"Visible",online?"WiFi on":"WiFi off");
        if (!storage) hint="Settings not saved";
        break;
    case Positions:
        header("UNVERIFIED NODES");
        if (!s.count) {
            row(17,"No nodes heard yet");
            row(30,"%s",preset);
            row(43,"Expiry %d min",ttlMinutes[ui.expiry]);
        } else {
            const auto& n=s.nodes[s.selected];
            char label[12], range[22];
            nodeText(n,label,range);
            row(12,"%d/%d %s %lus",s.selected+1,s.count,label,(unsigned long)((millis()-n.heard)/1000));
            row(21,"%s",range);
            row(30,"%s %s",presets[n.preset].name,n.type());
            if (n.positioned) {
                row(39,"Position %lus ago",(unsigned long)((millis()-n.positionTime)/1000));
                if (!ui.masked) row(48,"%+.5f %+.5f",n.lat*1e-7,n.lon*1e-7);
                else row(48,"Location hidden");
            } else row(40,"Signal %d dBm",n.rssi);
        }
        break;
    case GPS:
        header("GPS / GT-U7");
        row(13,"Receiver %s",gpsState());
        if (sats()>=0) row(23,"%d satellites",sats());
        else row(23,"Satellites --");
        if (fix() && gps.hdop.isValid() && gps.hdop.age()<5000) row(33,"HDOP %.1f",gps.hdop.hdop());
        else row(33,"HDOP --");
        if (fix()) row(43,"Fix age %lu ms",(unsigned long)gps.location.age());
        else row(43,"No current fix");
        break;
    case Activity:
        header("ACTIVITY / 15 MIN");
        row(12,"%lu frames",(unsigned long)rx.frames);
        row(21,"%lu positions",(unsigned long)rx.positions);
        {
            uint32_t peak=1;
            for (auto v:activity) if (v>peak) peak=v;
            for (int i=0;i<15;i++) {
                int h=1+int(19*activity[i]/peak);
                oled.fillRect(4+i*8,53-h,6,h,SSD1306_WHITE);
            }
        }
        break;
    case Menu: {
        header("SETTINGS");
        const char* labels[]={"Home","WiFi","Privacy","Units","Radio","Expiry","Screen","Light","GPS power"};
        const char* values[]={"Open",online?"Stop":"Start",ui.masked?"On":"Off",ui.metric?"Metric":"US",
            ui.single?"LongFast":"Cycle","","",ui.dim?"Dim":"Normal",ui.gps?"On":"Off"};
        for (int i=0;i<4;i++) {
            int k=(ui.cursor/4)*4+i;
            if (k>=Total) break;
            char value[12];
            snprintf(value,sizeof value,"%s",values[k]);
            if (k==Expiry) snprintf(value,sizeof value,"%d min",ttlMinutes[ui.expiry]);
            if (k==Screen) {
                if (sleepSeconds[ui.timeout]) snprintf(value,sizeof value,"%lus",(unsigned long)sleepSeconds[ui.timeout]);
                else strcpy(value,"Always");
            }
            row(12+i*11,"%c%-10s%s",ui.cursor==k?'>':' ',labels[k],value);
        }
        hint="Tap move  Hold apply";
        break;
    }
    case Access:
        header("PHONE DASHBOARD");
        if (online) {
            row(13,"WiFi MeshFinder");
            row(23,"Key %s",password);
            row(33,"http://192.168.4.1");
            row(43,"Off in %lu sec",(unsigned long)((apLifetime-(millis()-apSince))/1000));
        } else row(23,"WiFi failed");
        hint="Tap home   Hold stop";
        break;
    }
    row(56,"%s",hint);
    oled.display();
}
} // namespace

void setup() {
    Serial.begin(115200);
    pinMode(0,INPUT_PULLUP);
    pinMode(36,OUTPUT);
    digitalWrite(36,LOW);
    delay(100);
    Wire.begin(17,18);
    screenOK=oled.begin(SSD1306_SWITCHCAPVCC,0x3c,true,false);
    Wire.beginTransmission(0x3c);
    screenOK=(Wire.endTransmission()==0) && screenOK;
    storage=prefs.begin("mesh-stock",false);
    if (storage) ui.load(prefs.getUInt("prefs",ui.settings()));
    if (screenOK) {
        oled.setTextWrap(false);
        oled.dim(ui.dim);
        oled.clearDisplay();
        header("MESH FINDER / V3");
        row(24,"Stock OLED  v1.1-rc3");
        row(40,"Starting receiver...");
        oled.display();
    }
    pinMode(37,OUTPUT);
    battery();
    pinMode(46,OUTPUT);
    gpsPower();
    WiFi.persistent(false);
    web.on("/",HTTP_GET,[]{ web.send_P(200,"text/html; charset=utf-8",dashboard); });
    web.on("/api",HTTP_GET,api);
    SPI.begin(9,11,10,8);
    rx.tune(0,true);
    lastInput=millis();
    Serial.printf("Mesh Finder stock v1.1-rc3 OLED=%d radioErr=%d prefs=%d\n",screenOK,rx.error,storage);
    paint();
}
void loop() {
    while (ui.gps && uart.available()) if (gps.encode(uart.read())) lastSentence=millis();
    button();
    rx.poll(ui.single);
    sampleActivity();
    uint32_t now=millis();
    rx.store.expire(now,ttlMinutes[ui.expiry]*60000UL);
    if (now-lastBattery>=30000) battery();
    if (online) {
        if (millis()-apSince>=apLifetime) stopWeb();
        else web.handleClient();
    }
    static uint32_t health=0;
    if (now-health>=30000) {
        health=now;
        Serial.printf("uptime=%lu OLED=%d radioErr=%d gps=%s heap=%lu frames=%lu nodes=%d positions=%lu\n",
            (unsigned long)uptime(),screenOK,rx.error,gpsState(),(unsigned long)ESP.getFreeHeap(),(unsigned long)rx.frames,rx.store.count,(unsigned long)rx.positions);
    }
    if (now-lastPaint>=1000) { lastPaint=now; paint(); }
    delay(1);
}
