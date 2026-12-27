(()=>{
if(window.__CI_INIT__)return;window.__CI_INIT__=1;
const D=document,Q=(s,p=D)=>p.querySelector(s),nm=s=>(s||"").replace(/\s+/g," ").trim().replace(/[:：]\s*$/,"");
const el=(t,c,x)=>Object.assign(D.createElement(t),c?{className:c}:{},x!=null?{textContent:x}:{});
const grp=(t,its)=>{
const b=el("div","ci-b"),s=el("section","ci-c");
if(t)b.append(el("h3","ci-h",t));
for(const[c,l,v]of its){
const r=el("div",c[1]=="m"?"ci-row ci-m":"ci-row");
r.append(el("span","ci-k",l),el("span","ci-v",v));
s.append(r);
}
return b.append(s),b;
};
const run=()=>{
const tbl=Q("table.stats-table"),rows=tbl?.rows;if(!rows?.length)return;
const{g:gs=[],m:cm={}}=window.__CI_CFG__||{},mp={},b=[[],[],[]],sg=[];
for(const k in cm)mp[nm(k)]=cm[k];
for(const r of rows){
const[th,td]=r.cells;if(!td)continue;
const l=th.textContent.trim(),v=td.textContent.trim(),c=mp[nm(l)]||"2";
sg.push(l+v);b[+c[0]||0].push([c,l,v]);
}
const ss=sg+"",sr=tbl.parentElement,rt=sr?.parentElement;
if(!sr||tbl.dataset.ci==ss)return;
tbl.dataset.ci=ss;tbl.classList.add("ci-sr-only");rt?.classList.add("ci-r");sr.classList.add("ci-o1");
const st=Q(".ci-s",sr)||sr.appendChild(el("div","ci-s"));st.textContent="";
if(b[0].length)st.append(grp(gs[0],b[0]));
const rl=Q(".revlog-table"),rr=rl?.parentElement;
if(rr){rr.classList.add("ci-o2","ci-b");if(!Q(".ci-h",rr))rr.insertBefore(el("h3","ci-h",gs[3]||""),rl);rl.classList.add("ci-c");}
Q(".forgetting-curve")?.parentElement?.classList.add("ci-o3","ci-c");
if((b[1].length||b[2].length)&&rt){
const tl=Q(".ci-o4",rt)||rt.appendChild(el("div","ci-o4 ci-s"));tl.textContent="";
for(let j=1;j<3;j++)b[j].length&&tl.append(grp(gs[j],b[j]));
}
};
run();
new MutationObserver(ms=>{if(ms.some(m=>!m.target?.closest?.(".ci-s,.ci-o4")))run();}).observe(D.documentElement,{childList:true,subtree:true,characterData:true});
})();
