#include "Mesh.h"
#include "Controls.h"
#include <cassert>
using namespace mf;

int main() {
    assert(presets[0].mhz()==906.875f && channel("LongFast")==8);
    for (const auto& p:presets) assert(p.mhz()>=902 && p.mhz()<=928);
    Report r;
    uint8_t pos[]={8,3,18,10,13,1,0,0,0,21,255,255,255,255};
    assert(parse({pos,sizeof pos},r) && r.lat==1 && r.lon==-1);
    for (size_t k=0;k<sizeof pos;k++) assert(!parse({pos,k},r));
    pos[8]=127;
    assert(!parse({pos,sizeof pos},r));
    uint8_t malformed[20];
    memset(malformed,0xff,sizeof malformed);
    assert(!parse({malformed,sizeof malformed},r));
    uint8_t label[]={8,4,18,6,26,4,'N','<','1','"'};
    assert(parse({label,sizeof label},r) && !strcmp(r.label,"N_1_"));
    Store s;
    Report info=r, message;
    uint8_t hi[]={8,1,18,2,'h','i'};
    for (size_t k=0;k<sizeof hi;k++) assert(!parse({hi,k},message));
    assert(parse({hi,sizeof hi},message) && message.port==1 && !message.label[0]);
    assert(s.add({10,0,1},message));
    assert(s.count==1 && !s.nodes[0].positioned && s.nodes[0].kind==1);
    assert(s.add({10,10,2},info));
    assert(s.count==1 && !strcmp(s.nodes[0].name,"N_1_"));
    Report location{3,100,200};
    assert(s.add({10,20,3},location));
    assert(s.add({10,50,4},message));
    assert(!s.add({10,52,3},location));
    assert(s.nodes[0].positioned && s.nodes[0].lat==100 && s.nodes[0].positionTime==20);
    assert(s.add({10,60,5},location));
    assert(s.add({10,70,6},message));
    assert(!s.add({10,80,3},location));
    assert(!s.add({10,90,5},location));
    assert(s.nodes[0].heard==70 && s.nodes[0].positionTime==60);
    s.expire(160,100);
    assert(s.count==1 && !s.nodes[0].positioned && !s.nodes[0].lat);
    s.expire(170,100);
    assert(s.count==0);
    assert(s.add({1,UINT32_MAX-11,99},info));
    assert(s.add({1,UINT32_MAX-10,1},message));
    assert(!s.add({1,9,1},message) && s.nodes[0].heard==UINT32_MAX-10);
    assert(!strcmp(s.nodes[0].name,"N_1_"));
    for (uint32_t i=2;i<=21;i++) assert(s.add({i,i,i},message));
    assert(s.count==20 && s.nodes[0].id==21);
    s.selected=18;
    s.expire(25,10);
    assert(s.count==6 && s.nodes[s.selected].id==19);
    s.expire(31,10);
    assert(!s.count && s.selected==0);
    Controls c;
    assert(!c.masked && c.gps && !c.single);
    for (unsigned bits=0;bits<512;bits++) {
        Controls temp;
        temp.load(bits);
        assert(temp.settings()==bits);
    }
    int i=0;
    c.press(90,i,2);
    assert(c.page==Positions && i==0);
    c.press(90,i,2);
    assert(i==1);
    c.press(90,i,2);
    assert(c.page==GPS);
    c.press(800,i,2);
    c.press(90,i,2);
    assert(c.press(800,i,2) && c.page==Access);
    assert(c.press(800,i,2) && c.page==Overview);
    c.press(800,i,2);
    assert(!c.press(2000,i,2) && c.page==Overview);
    char text[22];
    rangeText(text,sizeof text,1609.344,359.9,false);
    assert(!strcmp(text,"000 N  1.0 mi"));
    rangeText(text,sizeof text,500,90,true);
    assert(!strcmp(text,"090 E  500 m"));
    puts("Core tests passed");
}
