#pragma once
#include <RadioLib.h>
#include <mbedtls/aes.h>
#include "Mesh.h"

namespace mf {
static volatile bool ready=false;
static void IRAM_ATTR received() { ready=true; }

class Receiver {
    SX1262 radio = new Module(8,14,12,13);
    uint32_t began=0;
    void accept(uint8_t* b, size_t len, uint32_t now) {
        if (len<=16 || little(b)!=UINT32_MAX || b[13]!=channel(presets[index].name)) return;
        uint32_t sender=little(b+4);
        if (!sender || sender==UINT32_MAX) return;
        // Only the default public channel. Never process direct messages.
        uint8_t nonce[16]{}, block[16]{};
        memcpy(nonce,b+8,4);
        memcpy(nonce+8,b+4,4);
        size_t offset=0;
        mbedtls_aes_context ctx;
        mbedtls_aes_init(&ctx);
        int err=mbedtls_aes_setkey_enc(&ctx,publicKey,128);
        if (!err) err=mbedtls_aes_crypt_ctr(&ctx,len-16,&offset,nonce,block,b+16,b+16);
        mbedtls_aes_free(&ctx);
        Report r;
        if (err || !parse({b+16,len-16},r)) return;
        Node node;
        node.id=sender;
        node.heard=now;
        node.packet=little(b+8);
        node.rssi=int(lround(radio.getRSSI()));
        node.snr=radio.getSNR();
        int hopLimit=b[12]&7, hopStart=(b[12]>>5)&7;
        node.hops=hopStart>0 && hopStart>=hopLimit?hopStart-hopLimit:-1;
        node.preset=index;
        if (store.add(node,r) && r.port==3) ++positions;
    }
public:
    Store store;
    int index=0, error=-1;
    uint32_t frames=0, positions=0;
    void tune(int i, bool reset=false) {
        const auto& p=presets[i];
        index=i;
        if (reset) {
            error=radio.begin(p.mhz(),p.bw,p.sf,p.cr,0x2b,10,16,1.8f,false);
            if (!error) error=radio.setDio2AsRfSwitch(true);
            if (!error) error=radio.setCRC(2);
            if (!error) radio.setDio1Action(received);
        } else {
            error=radio.standby();
            if (!error) error=radio.setFrequency(p.mhz());
            if (!error) error=radio.setBandwidth(p.bw);
            if (!error) error=radio.setSpreadingFactor(p.sf);
            if (!error) error=radio.setCodingRate(p.cr);
        }
        ready=false;
        if (!error) error=radio.startReceive();
        began=millis();
        if (error) Serial.printf("LoRa error %d\n",error);
    }
    void poll(bool single) {
        uint32_t now=millis();
        if (error) {
            if (now-began>=30000) tune(single?0:index,true);
            return;
        }
        if (ready) {
            ready=false;
            uint8_t packet[255];
            size_t len=radio.getPacketLength();
            if (len && len<=sizeof packet && radio.readData(packet,len)==RADIOLIB_ERR_NONE) {
                ++frames;
                accept(packet,len,now);
            }
            error=radio.startReceive();
            if (error) { began=now; return; }
        }
        if (single && index!=0) tune(0);
        else if (!single && now-began>=1000U*presets[index].seconds) tune((index+1)%presetCount);
    }
};
} // namespace mf
