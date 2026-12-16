#pragma once
#include <stdint.h>
#include <string.h>
#include <math.h>
#include <stdio.h>

namespace mf {
struct Preset {
    const char *name;
    float bw;
    uint8_t sf, cr, seconds;
    float mhz() const {
        uint32_t hash = 5381;
        for (auto p = name; *p; ++p) hash = hash * 33 + uint8_t(*p);
        return 902.0f + (hash % uint32_t(26000 / bw) + 0.5f) * bw / 1000;
    }
};
// Standard US presets plus the legacy VeryLongSlow channel.
constexpr Preset presets[] = {
    {"LongFast",250,11,5,12}, {"ShortTurbo",500,7,5,2}, {"ShortFast",250,7,5,2},
    {"ShortSlow",250,8,5,2}, {"MediumFast",250,9,5,3}, {"MediumSlow",250,10,5,4},
    {"LongMod",125,11,8,8}, {"LongSlow",125,12,8,10}, {"VLongSlow",62.5f,12,8,15},
    {"MediumTurbo",500,9,5,3}, {"LongTurbo",500,11,8,5}
};
constexpr int presetCount = sizeof presets / sizeof presets[0];
constexpr uint8_t publicKey[] = {0xd4,0xf1,0xbb,0x3a,0x20,0x29,0x07,0x59,
                                 0xf0,0xbc,0xff,0xab,0xcf,0x4e,0x69,0x01};
inline uint8_t channel(const char* name) {
    uint8_t h = 0;
    for (uint8_t b : publicKey) h ^= b;
    while (*name) h ^= *name++;
    return h;
}
inline uint32_t little(const uint8_t* p) {
    return p[0] | (uint32_t(p[1])<<8) | (uint32_t(p[2])<<16) | (uint32_t(p[3])<<24);
}

struct Field {
    uint32_t tag = 0, value = 0;
    const uint8_t* bytes = nullptr;
    size_t length = 0;
};
struct Reader {
    const uint8_t* ptr;
    size_t left;
    bool varint(uint64_t& v) {
        v = 0;
        for (int shift=0; shift<=63 && left; shift+=7) {
            uint8_t b = *ptr++;
            --left;
            if (shift==63 && b>1) return false;
            v |= uint64_t(b & 127) << shift;
            if (!(b & 128)) return true;
        }
        return false;
    }
    bool next(Field& f) {
        uint64_t t, n;
        if (!varint(t) || t<8 || t>UINT32_MAX) return false;
        f = {};
        f.tag = uint32_t(t);
        switch (t&7) {
        case 0:
            if (!varint(n)) return false;
            f.value = uint32_t(n);
            return true;
        case 1: n=8; break;
        case 2: if (!varint(n)) return false; break;
        case 5: n=4; break;
        default: return false;
        }
        if (n>left) return false;
        f.bytes=ptr;
        f.length=size_t(n);
        if ((t&7)==5) f.value=little(ptr);
        ptr+=f.length;
        left-=f.length;
        return true;
    }
};
struct Report {
    uint32_t port=0;
    int32_t lat=0, lon=0;
    int32_t altitude=0;
    bool hasAltitude=false;
    char label[5]{};
    char fullName[25]{};
    int hardware=-1, role=-1, battery=-1;
    float voltage=NAN, channelUse=NAN, airUse=NAN;
    float temperature=NAN, humidity=NAN, pressure=NAN;
};
inline void copyName(char* dst, size_t cap, const Field& f) {
    size_t n=f.length<cap-1?f.length:cap-1;
    for(size_t i=0;i<n;i++) {
        uint8_t c=f.bytes[i];
        dst[i]=(c<32 || c==127 || c=='|')?'_':char(c);
    }
    dst[n]=0;
}
inline float fieldFloat(const Field& f) {
    float result;
    uint32_t bits=f.value;
    memcpy(&result,&bits,sizeof result);
    return result;
}
// Count nonempty text broadcasts without copying their content into reports.
inline bool parse(Reader data, Report& out) {
    out = {};
    Field f;
    Reader body{nullptr,0};
    while (data.left) {
        if (!data.next(f)) return false;
        if (f.tag==8) out.port=f.value;
        if (f.tag==18) body={f.bytes,f.length};
    }
    if (out.port==1) return body.left!=0;
    if (out.port!=3 && out.port!=4 && out.port!=67) return false;
    bool lat=false, lon=false;
    bool useful=false;
    while (body.left) {
        if (!body.next(f)) return false;
        if (out.port==3) {
            if (f.tag==13) { out.lat=int32_t(f.value); lat=true; }
            if (f.tag==21) { out.lon=int32_t(f.value); lon=true; }
            if (f.tag==24) { out.altitude=int32_t(f.value); out.hasAltitude=true; }
        } else if (out.port==4) {
            if (f.tag==18) copyName(out.fullName,sizeof out.fullName,f);
            if (f.tag==26) {
                size_t n=f.length>4?4:f.length;
                for (size_t i=0;i<n;i++) {
                    char c=char(f.bytes[i]);
                    out.label[i]=((c>='A'&&c<='Z')||(c>='a'&&c<='z')||
                                  (c>='0'&&c<='9')||c=='-') ? c : '_';
                }
                out.label[n]=0;
            }
            if (f.tag==40) out.hardware=int(f.value);
            if (f.tag==56) out.role=int(f.value);
        } else if ((f.tag==18 || f.tag==26) && f.bytes) {
            Reader metrics{f.bytes,f.length};
            Field m;
            while(metrics.left) {
                if (!metrics.next(m)) return false;
                if (f.tag==18) {
                    if (m.tag==8 && m.value<=101) { out.battery=int(m.value); useful=true; }
                    if (m.tag==21) { out.voltage=fieldFloat(m); useful=true; }
                    if (m.tag==29) { out.channelUse=fieldFloat(m); useful=true; }
                    if (m.tag==37) { out.airUse=fieldFloat(m); useful=true; }
                } else {
                    if (m.tag==13) { out.temperature=fieldFloat(m); useful=true; }
                    if (m.tag==21) { out.humidity=fieldFloat(m); useful=true; }
                    if (m.tag==29) { out.pressure=fieldFloat(m); useful=true; }
                }
            }
        }
    }
    if (out.port==4) return out.label[0] || out.fullName[0];
    if (out.port==67) return useful;
    return lat && lon && (out.lat || out.lon) &&
           out.lat>=-900000000 && out.lat<=900000000 &&
           out.lon>=-1800000000 && out.lon<=1800000000;
}

struct Node {
    static constexpr uint8_t recentLimit=32;
    uint32_t id=0, heard=0, packet=0;
    int32_t lat=0, lon=0;
    int32_t altitude=0;
    bool hasAltitude=false;
    int rssi=0, preset=0;
    float snr=NAN;
    int hops=-1;
    char name[5]{};
    char fullName[25]{};
    int hardware=-1, role=-1, battery=-1;
    float voltage=NAN, channelUse=NAN, airUse=NAN;
    float temperature=NAN, humidity=NAN, pressure=NAN;
    uint32_t positionTime=0, positionPacket=0;
    bool positioned=false;
    uint32_t kind=0;
    uint32_t recent[recentLimit]{};
    uint8_t recentCount=0, recentNext=0;
    const char* type() const {
        return kind==1 ? "Text" : kind==4 ? "Info" : kind==67 ? "Telemetry" : "Position";
    }
};
struct Store {
    Node nodes[20]{};
    int count=0, selected=0;
    // A new sender may have no coordinates. Message activity and position
    // freshness have independent clocks, even for interleaved relays.
    bool add(Node n, const Report& r) {
        int oldest=0, slot=count;
        for (int i=0;i<count;i++) {
            if (nodes[i].id==n.id) {
                const Node& prev=nodes[i];
                for (uint8_t k=0;k<prev.recentCount;k++)
                    if (prev.recent[k]==n.packet) return false;
                slot=i;
                memcpy(n.name,prev.name,5);
                memcpy(n.fullName,prev.fullName,sizeof n.fullName);
                n.hardware=prev.hardware; n.role=prev.role; n.battery=prev.battery;
                n.voltage=prev.voltage; n.channelUse=prev.channelUse; n.airUse=prev.airUse;
                n.temperature=prev.temperature; n.humidity=prev.humidity; n.pressure=prev.pressure;
                n.lat=prev.lat;
                n.lon=prev.lon;
                n.altitude=prev.altitude;
                n.hasAltitude=prev.hasAltitude;
                n.positionTime=prev.positionTime;
                n.positionPacket=prev.positionPacket;
                n.positioned=prev.positioned;
                memcpy(n.recent,prev.recent,sizeof n.recent);
                n.recentCount=prev.recentCount;
                n.recentNext=prev.recentNext;
                break;
            }
            if (n.heard-nodes[i].heard>n.heard-nodes[oldest].heard) oldest=i;
        }
        n.kind=r.port;
        if (r.port==4) {
            if(r.label[0]) memcpy(n.name,r.label,5);
            if(r.fullName[0]) memcpy(n.fullName,r.fullName,sizeof n.fullName);
            if(r.hardware>=0) n.hardware=r.hardware;
            if(r.role>=0) n.role=r.role;
        }
        if (r.port==3) {
            n.positioned=true;
            n.positionTime=n.heard;
            n.positionPacket=n.packet;
            n.lat=r.lat;
            n.lon=r.lon;
            n.hasAltitude=r.hasAltitude;
            n.altitude=r.altitude;
        }
        if (r.port==67) {
            if(r.battery>=0) n.battery=r.battery;
            if(isfinite(r.voltage) && r.voltage>=0 && r.voltage<100) n.voltage=r.voltage;
            if(isfinite(r.channelUse) && r.channelUse>=0 && r.channelUse<=100) n.channelUse=r.channelUse;
            if(isfinite(r.airUse) && r.airUse>=0 && r.airUse<=100) n.airUse=r.airUse;
            if(isfinite(r.temperature) && r.temperature>-100 && r.temperature<150) n.temperature=r.temperature;
            if(isfinite(r.humidity) && r.humidity>=0 && r.humidity<=100) n.humidity=r.humidity;
            if(isfinite(r.pressure) && r.pressure>100 && r.pressure<1200) n.pressure=r.pressure;
        }
        n.recent[n.recentNext]=n.packet;
        n.recentNext=(n.recentNext+1)%Node::recentLimit;
        if (n.recentCount<Node::recentLimit) ++n.recentCount;
        if (slot==20) slot=oldest;
        if (slot==count) ++count;
        nodes[slot]=n;
        return true;
    }
    void expire(uint32_t now, uint32_t ttl) {
        int kept=0;
        uint32_t current=count ? nodes[selected].id : 0;
        selected=0;
        for (int i=0;i<count;i++) if (now-nodes[i].heard<ttl) {
            if (nodes[i].positioned && now-nodes[i].positionTime>=ttl) {
                nodes[i].positioned=false;
                nodes[i].lat=nodes[i].lon=0;
                nodes[i].hasAltitude=false;
            }
            if (nodes[i].id==current) selected=kept;
            nodes[kept++]=nodes[i];
        }
        count=kept;
    }
};
inline void rangeText(char* dst, size_t cap, double metres, double bearing, bool metric) {
    static const char* dirs[]={"N","NE","E","SE","S","SW","W","NW"};
    int deg=(int(lround(bearing))+360)%360;
    char distance[16];
    if (metric && metres<1000) snprintf(distance,sizeof distance,"%.0f m",metres);
    else if (metric) snprintf(distance,sizeof distance,"%.1f km",metres/1000);
    else if (metres<1609.344) snprintf(distance,sizeof distance,"%.0f ft",metres/0.3048);
    else snprintf(distance,sizeof distance,"%.1f mi",metres/1609.344);
    if (metres<1) snprintf(dst,cap,"<1 m");
    else snprintf(dst,cap,"%03d %s  %s",deg,dirs[((deg+22)/45)%8],distance);
}
} // namespace mf
