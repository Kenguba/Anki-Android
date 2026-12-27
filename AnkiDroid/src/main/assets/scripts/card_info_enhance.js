(()=>{
if(window.__CI_INIT__)return;window.__CI_INIT__=1;
const D=document,Q=(s,p=D)=>p.querySelector(s),nm=s=>(s||"").replace(/\s+/g," ").trim().replace(/[:：]\s*$/,"");
const el=(t,c,x)=>Object.assign(D.createElement(t),c?{className:c}:{},x!=null?{textContent:x}:{});
const card=(t,its,mo)=>{
const s=el("section","ci-c"),g=el("div","ci-g");
if(t)s.append(el("h3","ci-h",t));
for(const[c,l,v]of its){
const f=c[1],d=el("div",`ci-i${f=="h"?" ci-e":""}${f=="f"||f=="r"?" ci-w":""}${mo?" ci-m":""}`);
if(f=="r"){
const p=Math.min(100,Math.max(0,parseFloat(v)||0)),h=el("div","ci-bh"),tr=el("div","ci-bt"),bf=el("div","ci-bf");
h.append(el("span","ci-k",l),el("span","ci-v",v));
Object.assign(tr,{role:"progressbar",ariaLabel:l,ariaValueMin:"0",ariaValueMax:"100",ariaValueNow:""+Math.round(p)});
bf.style.width=p+"%";tr.append(bf);d.append(h,tr);
}else d.append(el("div","ci-k",l),el("div","ci-v",v));
g.append(d);
}
return s.append(g),s;
};
const run=()=>{
const tbl=Q("table.stats-table"),rows=tbl?.rows;if(!rows?.length)return;
const{g:gs=[],m:cm={}}=window.__CI_CFG__||{},mp={},b=[[],[],[],[]],sg=[];
for(const k in cm)mp[nm(k)]=cm[k];
for(const r of rows){
const[th,td]=r.cells;if(!td)continue;
const l=th.textContent.trim(),v=td.textContent.trim(),c=mp[nm(l)]||"3";
sg.push(l+v);b[+c[0]||0].push([c,l,v]);
}
const ss=sg+"",sr=tbl.parentElement,rt=sr?.parentElement;
if(!sr||tbl.dataset.ci==ss)return;
tbl.dataset.ci=ss;tbl.classList.add("ci-sr-only");rt?.classList.add("ci-r");sr.classList.add("ci-o1");
const st=Q(".ci-s",sr)||sr.appendChild(el("div","ci-s"));st.textContent="";
for(let j=0;j<3;j++)b[j].length&&st.append(card(gs[j],b[j],0));
if(b[3].length&&rt){const ir=Q(".ci-o6",rt)||rt.appendChild(el("div","ci-o6"));ir.textContent="";ir.append(card(gs[3],b[3],1));}
const rl=Q(".revlog-table"),rr=rl?.parentElement;
if(rr){rr.classList.add("ci-o4","ci-c");Q(".ci-h",rr)||rr.insertBefore(el("h3","ci-h",gs[4]||""),rl);}
Q(".forgetting-curve")?.parentElement?.classList.add("ci-o5","ci-c");
};
run();
new MutationObserver(ms=>{if(ms.some(m=>!m.target?.closest?.(".ci-s,.ci-o6")))run();}).observe(D.documentElement,{childList:true,subtree:true,characterData:true});
})();
