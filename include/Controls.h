#pragma once
#include <stdint.h>
namespace mf {
constexpr int ttlMinutes[]={10,30,60,5};
constexpr uint32_t sleepSeconds[]={60,120,0,30};
enum Page {Overview, Positions, GPS, Activity, Menu, Access};
enum Item {Home, Dashboard, Privacy, Units, Mode, Expiry, Screen, Brightness, GpsPower, Total};
struct Controls {
    Page page=Overview;
    int cursor=0;
    bool masked=true, single=false, metric=false, dim=false, gps=true;
    int expiry=0, timeout=0;
    uint32_t settings() const {
        return uint32_t(masked) | (single<<1) | (metric<<2) | (dim<<3) | (gps<<4) |
               (expiry<<5) | (timeout<<7);
    }
    void load(uint32_t v) {
        masked=v&1; single=v&2; metric=v&4; dim=v&8; gps=v&16;
        expiry=(v>>5)&3; timeout=(v>>7)&3;
    }
    // Returns true when the caller needs to start or stop the access point.
    bool press(uint32_t heldMs,int& selected,int count) {
        if (heldMs>=2000) { page=Overview; return false; }
        bool hold=heldMs>=800;
        if (page==Access) { page=Overview; return hold; }
        if (page!=Menu) {
            if (hold) { page=Menu; cursor=0; }
            else if (page==Overview) { page=Positions; selected=0; }
            else if (page==Positions) {
                if (selected+1<count) ++selected;
                else page=GPS;
            } else if (page==GPS) page=Activity;
            else page=Overview;
            return false;
        }
        if (!hold) { cursor=(cursor+1)%Total; return false; }
        switch (cursor) {
            case Home: page=Overview; break;
            case Dashboard: page=Access; return true;
            case Privacy: masked=!masked; break;
            case Units: metric=!metric; break;
            case Mode: single=!single; break;
            case Expiry: expiry=(expiry+1)%4; break;
            case Screen: timeout=(timeout+1)%4; break;
            case Brightness: dim=!dim; break;
            case GpsPower: gps=!gps; break;
        }
        return false;
    }
};
} // namespace mf
