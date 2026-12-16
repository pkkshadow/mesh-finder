#pragma once
#include <Arduino.h>
#include <NimBLEDevice.h>
#include <atomic>

// Versioned, newline-delimited records sent in paced 20-byte BLE notifications.
// The Android client reassembles them before parsing. No message text is sent.
namespace mf {
constexpr char BLE_SERVICE[]="d8681c80-6c36-4ee7-861f-6a1243242910";
constexpr char BLE_TX[]="d8681c81-6c36-4ee7-861f-6a1243242910";
constexpr char BLE_RX[]="d8681c82-6c36-4ee7-861f-6a1243242910";

class BleLink {
    struct ServerCallbacks : NimBLEServerCallbacks {
        BleLink* owner;
        explicit ServerCallbacks(BleLink* p):owner(p) {}
        void onDisconnect(NimBLEServer*, NimBLEConnInfo& info, int) override {
            if (owner->pairedHandle==info.getConnHandle()) {
                owner->paired=false;
                owner->pairedHandle=BLE_HS_CONN_HANDLE_NONE;
            }
            if (owner->active) NimBLEDevice::startAdvertising();
        }
        void onAuthenticationComplete(NimBLEConnInfo& info) override {
            if (info.isEncrypted() && info.isAuthenticated()) {
                owner->pairedHandle=info.getConnHandle();
                owner->paired=true;
            } else if (owner->pairedHandle==info.getConnHandle()) {
                owner->paired=false;
                owner->pairedHandle=BLE_HS_CONN_HANDLE_NONE;
            }
        }
    } callbacks{this};
    struct WriteCallbacks : NimBLECharacteristicCallbacks {
        BleLink* owner;
        explicit WriteCallbacks(BleLink* p):owner(p) {}
        void onWrite(NimBLECharacteristic* characteristic, NimBLEConnInfo& info) override {
            if (!info.isEncrypted() || !info.isAuthenticated() ||
                info.getConnHandle()!=owner->pairedHandle) return;
            const auto value=characteristic->getValue();
            if (value.size()!=8 || value.data()[0]!='C' || value.data()[1]!='|' ||
                value.data()[2]!='2' || value.data()[3]!='|' || value.data()[5]!='|' ||
                value.data()[7]!='\n') return;
            const char field=char(value.data()[4]), setting=char(value.data()[6]);
            const bool binary=field=='P' || field=='U' || field=='R' || field=='L' || field=='G';
            const bool indexed=field=='E' || field=='S';
            if ((binary && (setting=='0' || setting=='1')) ||
                (indexed && setting>='0' && setting<='3'))
                owner->command.store((uint16_t(field)<<8)|uint8_t(setting),std::memory_order_release);
        }
    } writeCallbacks{this};
    NimBLECharacteristic* tx=nullptr;
    std::atomic<uint16_t> command{0};
    char pending[2560]{};
    size_t used=0, offset=0;
    uint32_t lastNotify=0;
public:
    volatile bool paired=false;
    volatile uint16_t pairedHandle=BLE_HS_CONN_HANDLE_NONE;
    bool active=false;
    uint32_t passkey=0;
    bool start() {
        if (active) return true;
        used=offset=0;
        command.store(0);
        pairedHandle=BLE_HS_CONN_HANDLE_NONE;
        passkey=100000+esp_random()%900000;
        if (!NimBLEDevice::init("Mesh Finder")) return false;
        NimBLEDevice::setSecurityAuth(true,true,true);
        NimBLEDevice::setSecurityIOCap(BLE_HS_IO_DISPLAY_ONLY);
        NimBLEDevice::setSecurityPasskey(passkey);
        auto* server=NimBLEDevice::createServer();
        server->setCallbacks(&callbacks,false);
        auto* service=server->createService(BLE_SERVICE);
        tx=service->createCharacteristic(BLE_TX,NIMBLE_PROPERTY::NOTIFY);
        auto* rx=service->createCharacteristic(BLE_RX,NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_AUTHEN);
        rx->setCallbacks(&writeCallbacks);
        if (!server->start()) { NimBLEDevice::deinit(true); tx=nullptr; return false; }
        auto* advertising=NimBLEDevice::getAdvertising();
        advertising->addServiceUUID(BLE_SERVICE);
        active=advertising->start();
        if (!active) { NimBLEDevice::deinit(true); tx=nullptr; }
        return active;
    }
    void stop() {
        active=false;
        paired=false;
        pairedHandle=BLE_HS_CONN_HANDLE_NONE;
        used=offset=0;
        command.store(0);
        tx=nullptr;
        NimBLEDevice::deinit(true);
        passkey=0;
    }
    bool ready() const { return active && paired && used==offset; }
    bool takeCommand(char& field, char& value) {
        const uint16_t packed=command.exchange(0,std::memory_order_acquire);
        if (!packed) return false;
        field=char(packed>>8);
        value=char(packed&0xff);
        return true;
    }
    bool send(const char* line) {
        if (!active || !paired || !tx) return false;
        size_t len=strlen(line);
        if (len>sizeof pending-used) return false;
        memcpy(pending+used,line,len);
        used+=len;
        return true;
    }
    void poll() {
        if (!active || !paired || !tx) { used=offset=0; return; }
        if (used==offset || millis()-lastNotify<15) return;
        const size_t len=min(size_t(20),used-offset);
        if (tx->notify(reinterpret_cast<const uint8_t*>(pending+offset),len,pairedHandle)) {
            offset+=len;
            lastNotify=millis();
            if (offset==used) used=offset=0;
        }
    }
};
}
