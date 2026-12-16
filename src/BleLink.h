#pragma once
#include <Arduino.h>
#include <NimBLEDevice.h>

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
    NimBLECharacteristic* tx=nullptr;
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
        service->createCharacteristic(BLE_RX,NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_AUTHEN);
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
        tx=nullptr;
        NimBLEDevice::deinit(true);
        passkey=0;
    }
    bool ready() const { return active && paired && used==offset; }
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
