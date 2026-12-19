(()=>{
"use strict";
/*{{AA_JS}}*/
const $=id=>document.getElementById(id);
const hash=(i,j,s=0)=>{let h=Math.imul(i*374761393+j*668265263+s*1274126177,1274126177);h=(h^(h>>>13))>>>0;h=Math.imul(h,1103515245)>>>0;h=(h^(h>>>16))>>>0;return h/4294967296;};
const clamp=(x,a,b)=>Math.min(b,Math.max(a,x));
const lerp=(a,b,t)=>a+(b-a)*t;
const sstep=(a,b,x)=>{const t=clamp((x-a)/(b-a),0,1);return t*t*(3-2*t);};
const V2=THREE.Vector2;
const MPU=1.6; // metros por unidad

/* ================= MUNDO ================= */
const B=56,EXT=560,DT=[60,-120];
const isAve=i=>((i%3)+3)%3===0;
const hwOf=i=>isAve(i)?5.4:3.4;
const coastX=z=>300+40*Math.sin(z*.008)+15*Math.sin(z*.031);
const LAG=[-330,-300],lagR=a=>120+18*Math.sin(a*3+.7)+10*Math.sin(a*5);
function water(x,z){if(x>coastX(z))return true;const dx=x-LAG[0],dz=z-LAG[1];return Math.hypot(dx,dz)<lagR(Math.atan2(dz,dx));}
const urban=(x,z)=>Math.hypot(x-DT[0],z-DT[1])<500+90*Math.sin(Math.atan2(z-DT[1],x-DT[0])*3);
function spline(pts,n){const c=new THREE.CatmullRomCurve3(pts.map(p=>new THREE.Vector3(p[0],0,p[1])),false,'centripetal');return c.getSpacedPoints(n).map(v=>new V2(v.x,v.z));}

/* ---- ruta: solo por calles existentes de la cuadrícula ---- */
const RWP=[[0,448],[0,168],[168,168],[168,-168],[-56,-168],[-56,-392]].map(p=>new V2(p[0],p[1]));
const RNAMES=['Avenida Palmeras','Calle Coral','Bulevar Flamenco','Calle Manglar','Paseo Marina'];
const ROUTE=[],TURNS=[];
{
  ROUTE.push(RWP[0].clone());
  for(let k=1;k<RWP.length-1;k++){
    const A=RWP[k-1],Bp=RWP[k],C=RWP[k+1],d1=Bp.clone().sub(A).normalize(),d2=C.clone().sub(Bp).normalize(),r=9;
    const P1=Bp.clone().addScaledVector(d1,-r),P2=Bp.clone().addScaledVector(d2,r),cross=d1.x*d2.y-d1.y*d2.x;
    TURNS.push({dir:cross>0?'right':'left',street:RNAMES[k],at:ROUTE.length+6});
    for(let q=0;q<=12;q++){const t=q/12,a=1-t;ROUTE.push(new V2(a*a*P1.x+2*a*t*Bp.x+t*t*P2.x,a*a*P1.y+2*a*t*Bp.y+t*t*P2.y));}
  }
  ROUTE.push(RWP[RWP.length-1].clone());
}
const RSa=[0];for(let k=1;k<ROUTE.length;k++)RSa.push(RSa[k-1]+ROUTE[k].distanceTo(ROUTE[k-1]));
const L=RSa[RSa.length-1];
TURNS.forEach(t=>t.s=RSa[t.at]);TURNS.push({dir:'arrive',street:'Casa',s:L});
const S_LIGHT=TURNS[0].s-16; // semáforo antes del primer giro
function posAt(s,out){s=clamp(s,0,L);let lo=0,hi=RSa.length-1;while(hi-lo>1){const m=(lo+hi)>>1;if(RSa[m]<s)lo=m;else hi=m;}
  const t=(s-RSa[lo])/Math.max(1e-6,RSa[hi]-RSa[lo]);return out.set(lerp(ROUTE[lo].x,ROUTE[hi].x,t),lerp(ROUTE[lo].y,ROUTE[hi].y,t));}
const HW=spline([[-620,140],[-380,70],[-150,-30],[40,-70],[200,-30],[290,40],[420,120],[640,150]],120);
const HWC=[];for(let k=0;k<HW.length;k+=2)HWC.push(HW[k]);
const nearHW=(x,z)=>HWC.some(p=>Math.abs(p.x-x)<26&&Math.abs(p.y-z)<26&&Math.hypot(p.x-x,p.y-z)<24);

/* ================= GEOMETRÍA ================= */
function Rib(){this.p=[];this.s=[];this.i=[];}
Rib.prototype.add=function(P,hw,y,sArr){
  const base=this.p.length/3;
  for(let k=0;k<P.length;k++){
    const a=P[Math.max(0,k-1)],b=P[Math.min(P.length-1,k+1)],t=b.clone().sub(a).normalize();let n=new V2(-t.y,t.x),sc=1;
    if(k>0&&k<P.length-1){const t1=P[k].clone().sub(P[k-1]).normalize(),n1=new V2(-t1.y,t1.x),c=n.dot(n1);if(c>.3)sc=1/c;}
    this.p.push(P[k].x+n.x*hw*sc,y,P[k].y+n.y*hw*sc,P[k].x-n.x*hw*sc,y,P[k].y-n.y*hw*sc);
    const sv=sArr?sArr[k]:0;this.s.push(sv,sv);
    if(k>0){const o=base+(k-1)*2;this.i.push(o,o+1,o+2,o+1,o+3,o+2);}
  }
};
Rib.prototype.geo=function(){const g=new THREE.BufferGeometry();g.setAttribute('position',new THREE.Float32BufferAttribute(this.p,3));g.setAttribute('aS',new THREE.Float32BufferAttribute(this.s,1));g.setIndex(this.i);return g;};
// prismas de esquinas redondeadas (edificios suaves)
function rrect(x0,z0,x1,z1,r){r=Math.min(r,(x1-x0)/2-.01,(z1-z0)/2-.01);const P=[],seg=4,C=[[x1-r,z1-r,0],[x0+r,z1-r,Math.PI/2],[x0+r,z0+r,Math.PI],[x1-r,z0+r,1.5*Math.PI]];
  for(const [cx,cz,a0] of C)for(let q=0;q<=seg;q++){const a=a0+q/seg*Math.PI/2;P.push([cx+Math.cos(a)*r,cz+Math.sin(a)*r]);}return P;}
function Prisms(){this.p=[];this.n=[];}
Prisms.prototype.add=function(pts,h,y0=0,sides=true){
  const tri=THREE.ShapeUtils.triangulateShape(pts.map(p=>new V2(p[0],p[1])),[]);
  for(const t of tri)for(const k of [t[0],t[2],t[1]]){this.p.push(pts[k][0],y0+h,pts[k][1]);this.n.push(0,1,0);}
  if(!sides)return;
  const n=pts.length,cx=pts.reduce((a,p)=>a+p[0],0)/n,cz=pts.reduce((a,p)=>a+p[1],0)/n,EN=[];
  for(let k=0;k<n;k++){const a=pts[k],b=pts[(k+1)%n];let nx=b[1]-a[1],nz=-(b[0]-a[0]);const l=Math.hypot(nx,nz)||1;nx/=l;nz/=l;EN.push([nx,nz]);}
  const sgn=(()=>{const a=pts[0],b=pts[1];const e=EN[0];return(((a[0]+b[0])/2-cx)*e[0]+((a[1]+b[1])/2-cz)*e[1])<0?-1:1;})();
  for(let k=0;k<n;k++){const a=pts[k],b=pts[(k+1)%n];
    const na=[(EN[(k-1+n)%n][0]+EN[k][0])*sgn,(EN[(k-1+n)%n][1]+EN[k][1])*sgn],nb=[(EN[k][0]+EN[(k+1)%n][0])*sgn,(EN[k][1]+EN[(k+1)%n][1])*sgn];
    const la=Math.hypot(...na)||1,lb=Math.hypot(...nb)||1;
    const V=[[a,0,na,la],[b,h,nb,lb],[b,0,nb,lb],[a,0,na,la],[a,h,na,la],[b,h,nb,lb]];
    for(const [p,y,nn,l] of V){this.p.push(p[0],y0+y,p[1]);this.n.push(nn[0]/l,0,nn[1]/l);}
  }
};
Prisms.prototype.geo=function(){const g=new THREE.BufferGeometry();g.setAttribute('position',new THREE.Float32BufferAttribute(this.p,3));g.setAttribute('normal',new THREE.Float32BufferAttribute(this.n,3));return g;};
function polyMesh(pts,y,mat){const s=new THREE.Shape(pts.map(p=>new V2(p[0],-p[1])));const g=new THREE.ShapeGeometry(s,2);g.rotateX(-Math.PI/2);const m=new THREE.Mesh(g,mat);m.position.y=y;return m;}

/* ================= ESCENA ================= */
const canvas=$('c');
const renderer=new THREE.WebGLRenderer({canvas,antialias:true});
const scene=new THREE.Scene();scene.fog=new THREE.Fog(0xdedad3,150,330);scene.background=new THREE.Color(0xdedad3);
const camera=new THREE.PerspectiveCamera(40,1.6,1,1200);
const hemi=new THREE.HemisphereLight(0xffffff,0xb0b0b0,.86),dir=new THREE.DirectionalLight(0xffffff,.22);dir.position.set(-.4,1,.3);scene.add(hemi,dir);
const DS=THREE.DoubleSide;
const MAT={
  park:new THREE.MeshBasicMaterial({color:0x5f9c7c}),plate:new THREE.MeshBasicMaterial({color:0xb3b6b4,side:DS}),
  sand:new THREE.MeshBasicMaterial({color:0xcbb57d}),water:new THREE.MeshBasicMaterial({color:0x6bbfcc}),
  waterSoft:new THREE.MeshBasicMaterial({color:0x6bbfcc,transparent:true,opacity:.5}),
  edge:new THREE.MeshBasicMaterial({color:0xc2c5c3,side:DS}),road:new THREE.MeshBasicMaterial({color:0xd2d4d2,side:DS}),
  hwEdge:new THREE.MeshBasicMaterial({color:0xc2c5c3,side:DS}),hw:new THREE.MeshBasicMaterial({color:0xdcdedc,side:DS}),
  shadow:new THREE.MeshBasicMaterial({color:0x000000,transparent:true,opacity:.09,depthWrite:false,side:DS}),
  bshadow:new THREE.MeshBasicMaterial({color:0x000000,transparent:true,opacity:.07,depthWrite:false,side:DS}),
  bldg:new THREE.MeshLambertMaterial({color:0xcfd1cf})
};
const ground=new THREE.Mesh(new THREE.PlaneGeometry(4000,4000),MAT.park);ground.rotation.x=-Math.PI/2;scene.add(ground);
{
  const cp=[];for(let z=-900;z<=900;z+=12)cp.push([coastX(z),z]);cp.push([1500,900],[1500,-900]);
  const sp=[];for(let z=-900;z<=900;z+=12)sp.push([coastX(z)-28-10*Math.sin(z*.02),z]);for(let z=900;z>=-900;z-=12)sp.push([coastX(z)+2,z]);
  scene.add(polyMesh(sp,.015,MAT.sand),polyMesh(cp,.03,MAT.water));
  scene.add(polyMesh(cp.map(([x,z],k)=>k<cp.length-2?[x-5,z]:[x,z]),.02,MAT.waterSoft));
  const lp=[],lp2=[];for(let a=0;a<Math.PI*2;a+=.06){const r=lagR(a);lp.push([LAG[0]+Math.cos(a)*r,LAG[1]+Math.sin(a)*r]);lp2.push([LAG[0]+Math.cos(a)*(r+5),LAG[1]+Math.sin(a)*(r+5)]);}
  scene.add(polyMesh(lp,.03,MAT.water),polyMesh(lp2,.02,MAT.waterSoft));
}
// calles
const RE=new Rib(),RR=new Rib(),N0=Math.ceil(EXT/B);
for(let i=-N0;i<=N0;i++){
  const hw=hwOf(i);
  for(const axis of [0,1]){
    let run=[];const flush=()=>{if(run.length>1){RE.add(run,hw+1.5,.06);RR.add(run,hw,.1);}run=[];};
    for(let j=-N0;j<=N0;j++){const x=axis?i*B:j*B,z=axis?j*B:i*B;
      if(water(x,z)||(!isAve(i)&&!urban(x,z))){flush();continue;}run.push(new V2(x,z));}
    flush();
  }
}
const HE=new Rib(),HR=new Rib(),HS=new Rib();
[-8,8].forEach(o=>{const P=HW.map((p,k)=>{const a=HW[Math.max(0,k-1)],b=HW[Math.min(HW.length-1,k+1)],t=b.clone().sub(a).normalize();return new V2(p.x-t.y*o,p.y+t.x*o);});
  HS.add(P.map(p=>new V2(p.x+2.5,p.y+2.5)),7,.12);HE.add(P,7,1.6);HR.add(P,5.6,1.7);});
scene.add(new THREE.Mesh(RE.geo(),MAT.edge),new THREE.Mesh(RR.geo(),MAT.road),new THREE.Mesh(HS.geo(),MAT.shadow),new THREE.Mesh(HE.geo(),MAT.hwEdge),new THREE.Mesh(HR.geo(),MAT.hw));
// manzanas y edificios suaves
const PL=new Prisms(),BL=new Prisms(),SH=new Prisms();let nB=0;
for(let i=-N0;i<N0;i++)for(let j=-N0;j<N0;j++){
  const x0=i*B+hwOf(i)+3,x1=(i+1)*B-hwOf(i+1)-3,z0=j*B+hwOf(j)+3,z1=(j+1)*B-hwOf(j+1)-3,cx=(x0+x1)/2,cz=(z0+z1)/2;
  if(water(cx,cz)||water(x0,z0)||water(x1,z1)||water(x0,z1)||water(x1,z0))continue;
  if(!urban(cx,cz)||hash(i,j,3)<.1||coastX(cz)-x1<34)continue; // parque o campo: se queda verde
  PL.add(rrect(x0-3,z0-3,x1+3,z1+3,4),.03,0,false);
  const d=Math.hypot(cx-DT[0],cz-DT[1]),dn=Math.max(0,1-d/360);
  const sx=1+Math.floor(hash(i,j,4)*3),sz=1+Math.floor(hash(i,j,5)*2),xs=[x0],zs=[z0];
  for(let q=1;q<sx;q++)xs.push(lerp(x0,x1,q/sx+(hash(i,j,10+q)-.5)*.15));xs.push(x1);
  for(let q=1;q<sz;q++)zs.push(lerp(z0,z1,q/sz+(hash(i,j,20+q)-.5)*.15));zs.push(z1);
  for(let a=0;a<sx;a++)for(let b=0;b<sz;b++){
    if(hash(i*7+a,j*7+b,6)<.1)continue;
    const lx0=xs[a]+1.6,lx1=xs[a+1]-1.6,lz0=zs[b]+1.6,lz1=zs[b+1]-1.6;
    if(lx1-lx0<4||lz1-lz0<4)continue;
    if(nearHW((lx0+lx1)/2,(lz0+lz1)/2))continue;
    const r=hash(i*7+a,j*7+b,7);let h=.45+r*(.6+dn*2.2);if(hash(i*7+a,j*7+b,8)<.05*dn)h*=2.2;
    const rad=1.2+hash(i*7+a,j*7+b,9)*2.2;
    SH.add(rrect(lx0+1.2,lz0+1.2,lx1+1.8,lz1+1.8,rad+.6),0,.05,false);
    BL.add(rrect(lx0,lz0,lx1,lz1,rad),h);nB++;
  }
}
scene.add(new THREE.Mesh(PL.geo(),MAT.plate),new THREE.Mesh(SH.geo(),MAT.bshadow),new THREE.Mesh(BL.geo(),MAT.bldg));

/* ================= RUTA (misión rosa / destino azul) ================= */
const ROUTE_STYLES={mission:{c:0xff5fae,name:'Misión'},waypoint:{c:0x4f9dff,name:'Destino'}};
const RU={uCar:{value:0},uFar:{value:260},uCol:{value:new THREE.Color(0xff5fae)},uGlow:{value:.25}};
function rmat(kind){
  return new THREE.ShaderMaterial({uniforms:RU,side:DS,transparent:true,depthWrite:false,polygonOffset:true,polygonOffsetFactor:-3,
    vertexShader:'attribute float aS;varying float vS;void main(){vS=aS;gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);}',
    fragmentShader:'uniform float uCar;uniform float uFar;uniform vec3 uCol;uniform float uGlow;varying float vS;void main(){float d=vS-uCar;float a=smoothstep(1.,14.,d)*(1.-smoothstep(uFar*.5,uFar,d));'+
      (kind==='glow'?'gl_FragColor=vec4(uCol,a*uGlow);':kind==='core'?'gl_FragColor=vec4(uCol,a);':'gl_FragColor=vec4(mix(uCol,vec3(1.),.45),a*.55);')+'}'});
}
const rg=new Rib();rg.add(ROUTE,3.4,.3,RSa);const rc=new Rib();rc.add(ROUTE,1.7,.32,RSa);const rh=new Rib();rh.add(ROUTE,.5,.34,RSa);
scene.add(new THREE.Mesh(rg.geo(),rmat('glow')),new THREE.Mesh(rc.geo(),rmat('core')),new THREE.Mesh(rh.geo(),rmat('hi')));
const DEST=ROUTE[ROUTE.length-1];

/* ================= ICONOS (set propio) ================= */
const S=(d,extra='')=>`<svg viewBox="0 0 24 24" fill="currentColor">${d.startsWith('<')?d:`<path d="${d}"/>`}${extra}</svg>`;
const ST='fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"';
const CAT={food:'#ffb35c',night:'#c49bff',shop:'#ff7cc0',car:'#4fd3c4',health:'#ff6b6b',sport:'#9fe06a',travel:'#8fb4ff',home:'#3fbf8f',beauty:'#ffd75e'};
const ICONS={
  rest:{n:'Restaurante',c:'food',g:S('M6 2v7a2.2 2.2 0 0 0 1.6 2.1V22h2.2V11.1A2.2 2.2 0 0 0 11.4 9V2H10v6H9V2H8.2v6h-1V2zM17.5 2c-1.9 1.3-2.8 3.8-2.8 7v5.2h2V22h2.2V2z')},
  burger:{n:'Comida rápida',c:'food',g:S('M4 10.5C4 6.9 7.6 4 12 4s8 2.9 8 6.5zM3 12.5h18v2.2H3zM4 16.5h16V18a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3z')},
  cafe:{n:'Cafetería',c:'food',g:S('M3.5 7h12.5v6a5 5 0 0 1-5 5H8.5a5 5 0 0 1-5-5zM16 8.5h1.8a3.2 3.2 0 0 1 0 6.4H15.5l.5-2.1h1.8a1.1 1.1 0 0 0 0-2.2H16zM3 20h15v2H3zM8 2.5c1 1 1 2 0 3M11.5 2.5c1 1 1 2 0 3','')},
  bar:{n:'Bar de copas',c:'night',g:S('M3.5 3h17L13.2 11.4V18.5H17V21H7v-2.5h3.8v-7.1z')},
  music:{n:'Discoteca',c:'night',g:S('M12 3a9 9 0 0 0-9 9v6.5A2.5 2.5 0 0 0 5.5 21H8v-8H5.2v-1a6.8 6.8 0 0 1 13.6 0v1H16v8h2.5a2.5 2.5 0 0 0 2.5-2.5V12a9 9 0 0 0-9-9z')},
  shirt:{n:'Ropa',c:'shop',g:S('M8.5 3 3 6.2l2.2 5L7 10.3V21h10V10.3l1.8.9 2.2-5L15.5 3c-.4 1.8-1.8 3-3.5 3s-3.1-1.2-3.5-3z')},
  shoe:{n:'Zapatería',c:'shop',g:S('M2 16.5c0-2.6.7-6.3 2.4-7.6l3.9 3 2.9-1.3 3.4 3.1c2.5.6 7.4 1.3 7.4 4.2V20H2zM2 18.6h20')},
  basket:{n:'Supermercado',c:'shop',g:S('M3 9.5h18l-2.2 11H5.2z','<path d="M7.5 9.5 11 3.5M16.5 9.5 13 3.5" '+ST+'/>')},
  gas:{n:'Gasolinera',c:'car',g:S('M4.5 3h9.5v18H4.5zM6.8 5.4v4.8h5V5.4z','<path d="M14 8.5h2l2.3 2.3V18a1.3 1.3 0 0 0 2.6 0V8.6L18 5.8" '+ST+'/>')},
  wrench:{n:'Taller',c:'car',g:S('M21.3 6.8a5.4 5.4 0 0 1-7.1 5.1L5.6 20.5 3.5 18.4l8.6-8.6A5.4 5.4 0 0 1 17.2 2.7L14 5.9l.9 3.2 3.2.9z')},
  park:{n:'Aparcamiento',c:'car',g:S('M6 3h7.3a5.2 5.2 0 0 1 0 10.4H10V21H6zm4 3.8v2.8h3.2a1.4 1.4 0 0 0 0-2.8z')},
  hospital:{n:'Hospital',c:'health',imp:1,g:S('M9 3h6v6h6v6h-6v6H9v-6H3V9h6z')},
  gym:{n:'Gimnasio',c:'sport',g:S('M1.5 10H3V8h3.2v8H3v-2H1.5zM22.5 10H21V8h-3.2v8H21v-2h1.5zM7 6.5h2.5v11H7zM14.5 6.5H17v11h-2.5zM9.5 11h5v2h-5z')},
  golf:{n:'Club de golf',c:'sport',g:S('M7 2h2.2v17H7zM9.2 2.6 18 6.5l-8.8 3.9z','<ellipse cx="8" cy="20.5" rx="5" ry="1.6"/><circle cx="16.5" cy="18.5" r="1.8"/>')},
  anchor:{n:'Puerto deportivo',c:'travel',g:S('M12 2a3 3 0 0 1 1.1 5.8V10H17v2h-3.9v7.8a7 7 0 0 0 5.7-4.8H16l3.5-4 3.5 4h-2.1A9 9 0 0 1 3.1 15H1l3.5-4L8 15H5.2a7 7 0 0 0 5.7 4.8V12H7v-2h3.9V7.8A3 3 0 0 1 12 2zm0 2a1 1 0 1 0 0 2 1 1 0 0 0 0-2z')},
  plane:{n:'Aeropuerto',c:'travel',imp:1,g:S('M21 16v-2l-8-5V3.5a1.5 1.5 0 0 0-3 0V9l-8 5v2l8-2.5V19l-2 1.5V22l3.5-1 3.5 1v-1.5L13 19v-5.5z')},
  home:{n:'Casa (destino)',c:'home',g:S('M12 3 2 11.2h3V21h5.2v-6h3.6v6H19v-9.8h3z')},
  cut:{n:'Peluquería',c:'beauty',g:S('<circle cx="6" cy="18" r="3" '+ST+'/><circle cx="18" cy="18" r="3" '+ST+'/><path d="M8 15.6 18.5 3M16 15.6 5.5 3" '+ST+'/>')}
};
// cada icono colocado donde tiene sentido (junto a la ruta, en la costa, en el campo…)
const POIS=[
  ['wrench',-28,420],['gas',28,308,1],['burger',-28,252],['basket',84,252],['cafe',84,196],['shirt',140,140],['shoe',196,84],
  ['bar',196,-28],['hospital',140,-84,1],['gym',196,-140],['rest',84,-196],['cut',28,-140],['music',-84,-252],['park',-28,-308],
  ['home',-84,-412,1],['anchor',coastX(80)-6,80,1],['plane',-450,380,1],['golf',-290,300]
].map(([k,x,z,edge])=>({k,p:new THREE.Vector3(x,0,z),edge:!!edge}));
const FILE={"rest": "restaurante", "burger": "comida-rapida", "cafe": "cafeteria", "bar": "bar", "music": "discoteca", "shirt": "ropa", "shoe": "zapateria", "basket": "supermercado", "gas": "gasolinera", "wrench": "taller", "park": "aparcamiento", "hospital": "hospital", "gym": "gimnasio", "golf": "golf", "anchor": "puerto", "plane": "aeropuerto", "home": "casa", "cut": "peluqueria"};
const REG={};
function iconEl(k){const d=document.createElement('div');d.className='poi blip';const I=ICONS[k];d.style.background=CAT[I.c];if(I.imp)d.style.boxShadow='0 0 0 2.5px #fff,0 0 0 4.5px #e0605e,0 2px 6px rgba(0,0,0,.35)';d.innerHTML=I.g;d.title=I.n;d.dataset.k=k;(REG[k]=REG[k]||[]).push(d);return d;}
POIS.forEach(o=>{o.el=iconEl(o.k);$('pois').appendChild(o.el);});
Object.keys(ICONS).forEach(k=>{const r=document.createElement('div');const e=iconEl(k);e.classList.remove('blip');r.appendChild(e);const sp=document.createElement('span');sp.innerHTML=ICONS[k].n+'<small style="display:block;opacity:.55;font-size:11px">'+FILE[k]+'.png</small>';r.appendChild(sp);$('legend').appendChild(r);});
/* ---- recursos propios del usuario: iconos y logo (se cargan desde su dispositivo) ---- */
const norm=s=>s.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g,'').replace(/\.[a-z0-9]+$/,'').replace(/[\s_]+/g,'-');
const BYFILE={};for(const k in FILE)BYFILE[FILE[k]]=k;
function applyIcon(k,url){(REG[k]||[]).forEach(el=>{el.innerHTML='<img src="'+url+'" style="width:100%;height:100%;object-fit:contain;display:block">';el.style.background='transparent';el.style.boxShadow='none';});}
function applyLogo(url){$('logo').innerHTML='<img src="'+url+'" style="height:64px;max-width:220px;object-fit:contain;display:block">';$('logo').style.background='transparent';$('logo').style.boxShadow='none';$('logo').style.padding='0';}
function readFile(f){return new Promise(r=>{const fr=new FileReader();fr.onload=()=>r(fr.result);fr.readAsDataURL(f);});}
const save=(k,v)=>{try{localStorage.setItem('nm_asset_'+k,v);}catch(e){}};
$('fIcons').onchange=async e=>{let ok=0,miss=[];for(const f of e.target.files){const k=BYFILE[norm(f.name)];if(!k){miss.push(f.name);continue;}const u=await readFile(f);applyIcon(k,u);save(k,u);ok++;}
  toast(ok+' icono(s) cargado(s)'+(miss.length?' · sin asignar: '+miss.slice(0,2).join(', '):''));};
$('fLogo').onchange=async e=>{const f=e.target.files[0];if(!f)return;const u=await readFile(f);applyLogo(u);save('logo',u);toast('Logo cargado: saldrá al parar');};
$('fReset').onclick=()=>{try{Object.keys(localStorage).filter(k=>k.startsWith('nm_asset_')).forEach(k=>localStorage.removeItem(k));}catch(e){}location.reload();};
try{for(const k in FILE){const v=localStorage.getItem('nm_asset_'+k);if(v)applyIcon(k,v);}const lg=localStorage.getItem('nm_asset_logo');if(lg)applyLogo(lg);}catch(e){}
const BLIPS=[[150,-260],[-140,-60],[230,130]].map(([x,z])=>new THREE.Vector3(x,0,z));

/* ================= PALETAS DINÁMICAS ================= */
const NUM=new Set(['glow','light']);
const P=o=>{const r={};for(const k in o)r[k]=NUM.has(k)?o[k]:new THREE.Color(o[k]);return r;};
const NIGHT=P({ground:0x2b2a46,road:0x4c4a72,edge:0x3a3858,hw:0x57547e,bldg:0x3e3e62,water:0x1c3156,park:0x223648,sand:0x4a4256,fog:0x2a2546,bgA:0x0f0c1c,bgB:0x2c2346,glow:.55,light:.85});
const DAWN=P({ground:0x9a96a0,road:0xbdb8c0,edge:0xaca7b1,hw:0xc8c3cb,bldg:0xb0abb5,water:0x5f93ae,park:0x5f8a78,sand:0xc0a682,fog:0xd6b5ae,bgA:0x6a4f55,bgB:0x3d405e,glow:.32,light:.95});
const DAY=P({ground:0xb3b6b4,road:0xd2d4d2,edge:0xc2c5c3,hw:0xdcdedc,bldg:0xcfd1cf,water:0x6bbfcc,park:0x5f9c7c,sand:0xcbb57d,fog:0xdedad3,bgA:0x2f2b27,bgB:0x5a5146,glow:.22,light:1});
const DUSK=P({ground:0xa48c84,road:0xcbb0a2,edge:0xb89c90,hw:0xd5b9aa,bldg:0xbca093,water:0x5c84a6,park:0x6e7f6c,sand:0xd09a70,fog:0xf0aa8a,bgA:0x3a2220,bgB:0x2b2340,glow:.38,light:.95});
const KEYS=[[0,NIGHT],[5,NIGHT],[6.6,DAWN],[9,DAY],[16.6,DAY],[19.1,DUSK],[21,NIGHT],[24,NIGHT]];
const cur=P({ground:0,road:0,edge:0,hw:0,bldg:0,water:0,park:0,sand:0,fog:0,bgA:0,bgB:0,glow:0,light:1});
const WX={clear:{c:0,r:0,f:0},cloudy:{c:1,r:0,f:.15},rain:{c:.8,r:1,f:.35},fog:{c:.4,r:0,f:1}};
const st={hour:12,auto:true,wk:'clear',w:{c:0,r:0,f:0},drive:true,mul:1,rs:'mission',zoom:1,paused:false};
const tmp=new THREE.Color(),grayC=new THREE.Color(),rainTint=new THREE.Color(0x5a6a8a),fogW=new THREE.Color(),routeC=new THREE.Color(0xff5fae);
const css=c=>'#'+c.getHexString();
function palette(dt){
  const h=st.hour;let a=KEYS[0],b=KEYS[1];for(let k=0;k<KEYS.length-1;k++)if(h>=KEYS[k][0]&&h<=KEYS[k+1][0]){a=KEYS[k];b=KEYS[k+1];break;}
  const t=sstep(0,1,(h-a[0])/Math.max(1e-6,b[0]-a[0])),w=st.w;
  for(const k in cur){
    if(NUM.has(k)){cur[k]=lerp(a[1][k],b[1][k],t);continue;}
    cur[k].copy(a[1][k]).lerp(b[1][k],t);
    const l=cur[k].r*.3+cur[k].g*.59+cur[k].b*.11;grayC.setRGB(l,l,l*1.02);
    cur[k].lerp(grayC,w.c*.45).multiplyScalar(1-w.c*.08-w.r*.22);
    if(w.r>0)cur[k].lerp(tmp.copy(rainTint).multiplyScalar(.4+l*.8),w.r*.18);
  }
  fogW.copy(cur.fog).lerp(tmp.setRGB(.9,.9,.92).multiplyScalar(.35+.65*Math.min(1,cur.light)),w.f*.55);
  MAT.park.color.copy(cur.park);MAT.plate.color.copy(cur.ground);MAT.road.color.copy(cur.road);MAT.edge.color.copy(cur.edge);MAT.hwEdge.color.copy(cur.edge);
  MAT.hw.color.copy(cur.hw);MAT.water.color.copy(cur.water);MAT.waterSoft.color.copy(cur.water);MAT.sand.color.copy(cur.sand);MAT.bldg.color.copy(cur.bldg);
  scene.fog.color.copy(fogW);scene.background.copy(fogW);
  scene.fog.near=lerp(150,40,w.f)-w.r*30;scene.fog.far=lerp(330,200,w.f)-w.r*60;
  routeC.lerp(tmp.setHex(ROUTE_STYLES[st.rs].c),Math.min(1,dt*6));
  RU.uCol.value.copy(routeC);RU.uGlow.value=cur.glow;RU.uFar.value=scene.fog.far*.85;
  hemi.intensity=.86*cur.light;dir.intensity=.22*cur.light*(1-w.c*.5);
  $('world').style.background=`radial-gradient(120% 90% at 50% 0%,${css(cur.bgB)} 0%,${css(cur.bgA)} 75%)`;
  $('haze').style.background=`linear-gradient(to bottom,${css(fogW)}cc 0%,${css(fogW)}55 16%,transparent 38%)`;
  const rc=css(routeC);document.documentElement.style.setProperty('--route',rc);$('wp').style.background=rc;
}
const PN=1400,rp=new Float32Array(PN*6),drop=new Float32Array(PN*3);
for(let k=0;k<PN;k++){drop[k*3]=(Math.random()-.5)*200;drop[k*3+1]=Math.random()*70;drop[k*3+2]=(Math.random()-.5)*200;}
const rG=new THREE.BufferGeometry();rG.setAttribute('position',new THREE.BufferAttribute(rp,3));
const rain=new THREE.LineSegments(rG,new THREE.LineBasicMaterial({color:0xd8e2ff,transparent:true,opacity:.35,fog:false}));rain.frustumCulled=false;scene.add(rain);
function updRain(dt,cx,cz){const n=Math.floor(PN*st.w.r);rain.visible=n>0;rG.setDrawRange(0,n*2);
  for(let k=0;k<n;k++){let x=drop[k*3],y=drop[k*3+1]-dt*90,z=drop[k*3+2];if(y<0||Math.abs(x-cx)>100||Math.abs(z-cz)>100){x=cx+(Math.random()-.5)*200;z=cz+(Math.random()-.5)*200;y=50+Math.random()*25;}
    drop[k*3]=x;drop[k*3+1]=y;drop[k*3+2]=z;rp.set([x,y,z,x+.6,y+5,z],k*6);}rG.attributes.position.needsUpdate=true;}

/* ================= MOVIMIENTO ================= */
let s=0,v=0,fade=0,carYaw=0,camYaw=0,camH=112,camB=54,camA=26,fov=40,lightWait=0,lightDone=false,arriveWait=0,stillT=0;
const pos=new V2(),p2=new V2(),p3=new V2();
const angD=(a,b)=>{let d=b-a;while(d>Math.PI)d-=2*Math.PI;while(d<-Math.PI)d+=2*Math.PI;return d;};
const yawAt=x=>{posAt(x,p2);posAt(Math.min(L,x+3),p3);return Math.atan2(p3.x-p2.x,p3.y-p2.y);};
carYaw=camYaw=yawAt(0);
const nextTurn=()=>TURNS.find(q=>q.s>s+.5)||TURNS[TURNS.length-1];
function restart(){s=0;v=0;lightDone=false;lightWait=0;arriveWait=0;carYaw=camYaw=yawAt(0);first=true;}
const camP=new THREE.Vector3(),camL=new THREE.Vector3();let first=true;
function step(dt){
  const vmax=24*st.mul,nt=nextTurn(),dn=nt.s-s;
  let vt=vmax;
  if(nt.dir!=='arrive')vt=Math.min(vt,7+Math.max(0,dn-4)*.42);
  vt=Math.min(vt,Math.max(0,(L-s-.3))*.45);
  if(!lightDone){const dl=S_LIGHT-s;if(dl<60)vt=Math.min(vt,Math.max(0,dl)*.5);if(dl<.6&&v<.6){lightWait+=dt;vt=0;if(lightWait>4){lightDone=true;toast('Semáforo en verde');}}}
  if(st.paused)vt=0;
  v+=(vt-v)*Math.min(1,dt*(vt<v?2:.9));if(v<.02&&vt===0)v=0;s=Math.min(L,s+v*dt);
  if(s>=L-.6){arriveWait+=dt;if(arriveWait>4&&fade===0)fade=1.4;}
  if(fade>0){const was=fade;fade-=dt;if(was>.7&&fade<=.7)restart();$('c').style.opacity=.95*(fade>.7?(fade-.7)/.7:1-fade/.7);if(fade<=0){fade=0;$('c').style.opacity=.95;}}
  stillT=v<.4?stillT+dt:0;$('logo').classList.toggle('on',stillT>1);
  posAt(s,pos);
  const ty=yawAt(s);carYaw+=angD(carYaw,ty)*Math.min(1,dt*10);
  camYaw+=angD(camYaw,carYaw)*Math.min(1,dt*(st.drive?2.2:3));
  const sp=st.drive?v:14,turn=st.drive?clamp(1-(dn-6)/40,0,1)*(nt.dir==='arrive'?0:1):0,z=st.zoom;
  const tH=(108+sp*1.5-turn*16)*z,tB=(52+sp*.75-turn*8)*z,tA=26+sp*.35,tF=38+(st.drive?v*.18:2);
  const r=first?1:Math.min(1,dt*1.6);camH=lerp(camH,tH,r);camB=lerp(camB,tB,r);camA=lerp(camA,tA,r);fov=lerp(fov,tF,r);
  const sx=Math.sin(camYaw),sz=Math.cos(camYaw);
  camP.set(pos.x-sx*camB,camH,pos.y-sz*camB);camL.set(pos.x+sx*camA,0,pos.y+sz*camA);
  camera.position.copy(camP);camera.lookAt(camL);
  if(Math.abs(camera.fov-fov)>.01){camera.fov=fov;camera.updateProjectionMatrix();}
  RU.uCar.value=s;first=false;
}

/* ================= HUD ================= */
const vtmp=new THREE.Vector3();let W=1,H=1;
function proj(x,y,z){vtmp.set(x,y,z).project(camera);return [(vtmp.x*.5+.5)*W,(-vtmp.y*.5+.5)*H,vtmp.z];}
function place(el,x,y,rot){el.style.transform=`translate(${x-el.offsetWidth/2}px,${y-el.offsetHeight/2}px)`+(rot!==undefined?` rotate(${rot}rad)`:'');}
function clampEdge(x,y,z,me,m){if(z>1){x=W-x;y=H+60;}let edge=false;
  if(x<m||x>W-m||y<m||y>H-m){const dx=x-me[0],dy=y-me[1],tx=dx>0?(W-m-me[0])/dx:(m-me[0])/dx,ty=dy>0?(H-m-me[1])/dy:(m-me[1])/dy,t=Math.min(Math.abs(tx),Math.abs(ty));x=me[0]+dx*t;y=me[1]+dy*t;edge=true;}
  return [x,y,edge];}
const IC={
  right:'<svg viewBox="0 0 48 48" fill="none" stroke="#fff" stroke-width="5" stroke-linecap="round" stroke-linejoin="round"><path d="M14 42V24a6 6 0 0 1 6-6h16"/><path d="M29 10l8 8-8 8"/></svg>',
  left:'<svg viewBox="0 0 48 48" fill="none" stroke="#fff" stroke-width="5" stroke-linecap="round" stroke-linejoin="round"><path d="M34 42V24a6 6 0 0 0-6-6H12"/><path d="M19 10l-8 8 8 8"/></svg>',
  arrive:'<svg viewBox="0 0 48 48"><path d="M24 4a13 13 0 0 0-13 13c0 10 13 26 13 26s13-16 13-26A13 13 0 0 0 24 4z" fill="#fff"/><circle cx="24" cy="17" r="5" fill="#141418"/></svg>',
  stop:'<svg viewBox="0 0 48 48"><rect x="15" y="4" width="18" height="40" rx="6" fill="#2a2a30" stroke="#fff" stroke-width="3"/><circle cx="24" cy="14" r="5" fill="#ff4d4d"/><circle cx="24" cy="24" r="5" fill="#555"/><circle cx="24" cy="34" r="5" fill="#555"/></svg>'
};
const pad=n=>String(n).padStart(2,'0');
const fmtD=m=>m>=1000?(m/1000).toFixed(1).replace('.',',')+' km':Math.max(10,Math.round(m/10)*10)+' m';
let lastIc='',hudT=0,toastT=0;const lastT={};
const setT=(id,t)=>{if(lastT[id]!==t){$(id).textContent=t;lastT[id]=t;}};
function toast(t){$('toast').textContent=t;$('toast').classList.add('on');toastT=2.2;}
function hud(dt){
  const me=proj(pos.x,.3,pos.y);
  place($('me'),me[0],me[1],-angD(camYaw,carYaw));
  const [wx,wy]=clampEdge(...proj(DEST.x,.3,DEST.y),me,2);place($('wp'),wx,wy);
  const fx=Math.sin(camYaw),fz=Math.cos(camYaw),ddx=-fx,ddy=fz,cx=W/2,cy=H*.6;
  const tt=Math.min(Math.abs(ddx)>1e-4?(W/2)/Math.abs(ddx):1e9,Math.abs(ddy)>1e-4?(ddy<0?cy:H-cy)/Math.abs(ddy):1e9);
  place($('north'),cx+ddx*tt,cy+ddy*tt);
  POIS.forEach(o=>{const [x,y,z]=proj(o.p.x,.3,o.p.z);const inside=z<1&&x>16&&x<W-16&&y>16&&y<H-16;
    if(inside){o.el.style.opacity=1;place(o.el,x,y);}else if(o.edge){const [ex,ey]=clampEdge(x,y,z,me,0);o.el.style.opacity=1;place(o.el,ex,ey);}else o.el.style.opacity=0;});
  BLIPS.forEach((b,k)=>{const el=$('d'+k),[x,y,z]=proj(b.x,.3,b.z),vis=z<1&&x>12&&x<W-12&&y>12&&y<H-12;el.style.display=vis?'block':'none';if(vis)place(el,x,y);});
  if(toastT>0){toastT-=dt;if(toastT<=0)$('toast').classList.remove('on');}
  hudT+=dt;if(hudT<.12)return;hudT=0;
  const nt=nextTurn(),dm=(nt.s-s)*MPU,atLight=!lightDone&&S_LIGHT-s<1.5&&v<.6,arrived=s>=L-.6;
  const k=arrived?'arrive':atLight?'stop':nt.dir;
  if(lastIc!==k){$('ticon').innerHTML=IC[k];lastIc=k;}
  if(arrived){setT('tdist','Has llegado');setT('tstreet','Casa · Paseo Marina');}
  else if(atLight){setT('tdist','Semáforo');setT('tstreet','Espera · luego '+(nt.dir==='right'?'derecha':'izquierda'));}
  else{setT('tdist',fmtD(dm));setT('tstreet',nt.street);}
  const i=TURNS.indexOf(nt),nn=TURNS[i+1];
  if(nn&&!arrived){$('next').style.display='flex';const lbl=nn.dir==='arrive'?'Destino':(nn.dir==='right'?'Luego a la derecha':'Luego a la izquierda');
    const key='next'+i;if(lastT.next!==key){$('next').innerHTML=(nn.dir==='arrive'?IC.arrive:IC[nn.dir]).replace('width','w')+'<span>'+lbl+' · '+nn.street+'</span>';lastT.next=key;}}
  else $('next').style.display='none';
  const rem=Math.max(0,(L-s)*MPU),mins=arrived?0:Math.max(1,Math.ceil(rem/12/60)),now=new Date();now.setMinutes(now.getMinutes()+mins);
  setT('eArr',now.getHours()+':'+pad(now.getMinutes()));setT('eMin',String(mins));setT('eKm',(rem/1000).toFixed(1).replace('.',','));
  setT('hrv',pad(Math.floor(st.hour))+':'+pad(Math.floor((st.hour%1)*60)));if(st.auto)$('hr').value=st.hour;
}

/* ================= CONTROLES ================= */
$('bSkin').onclick=()=>$('panel').classList.toggle('on');
$('bStop').onclick=()=>{st.paused=!st.paused;$('bStop').innerHTML=st.paused?'<svg viewBox="0 0 24 24" fill="#fff"><path d="M7 4v16l13-8z"/></svg>':'<svg viewBox="0 0 24 24" fill="#fff"><rect x="6" y="5" width="4" height="14" rx="1"/><rect x="14" y="5" width="4" height="14" rx="1"/></svg>';};
$('rstyle').onclick=e=>{const b=e.target.closest('button');if(!b)return;st.rs=b.dataset.r;[...$('rstyle').children].forEach(x=>x.classList.toggle('on',x===b));toast('Trazo: '+ROUTE_STYLES[st.rs].name);};
$('zIn').onclick=()=>st.zoom=clamp(st.zoom*.85,.5,2);$('zOut').onclick=()=>st.zoom=clamp(st.zoom*1.18,.5,2);$('bRec').onclick=()=>{st.zoom=1;};
$('hr').oninput=e=>{st.hour=+e.target.value;st.auto=false;$('auto').checked=false;};
$('auto').onchange=e=>st.auto=e.target.checked;$('drive').onchange=e=>st.drive=e.target.checked;
$('spd').oninput=e=>{st.mul=+e.target.value;$('sv').textContent='x'+st.mul.toFixed(1).replace('.',',');};
$('wx').onclick=e=>{const b=e.target.closest('button');if(!b)return;st.wk=b.dataset.w;[...$('wx').children].forEach(x=>x.classList.toggle('on',x===b));};
window.__t={set(h,w){st.hour=h;st.auto=false;if(w){st.wk=w;Object.assign(st.w,WX[w]);}},jump(x){s=x<0?L+x:x;first=true;carYaw=camYaw=yawAt(s);if(s>S_LIGHT)lightDone=true;},
  rs(r){st.rs=r;routeC.setHex(ROUTE_STYLES[r].c);},L:()=>L,S_LIGHT:()=>S_LIGHT,nB:()=>nB,panel(){$('panel').classList.add('on');},pause(){st.paused=true;}};

function resize(){AA.fit();const m=$('mm');W=m.clientWidth;H=m.clientHeight;renderer.setPixelRatio(Math.min(2.5,(window.devicePixelRatio||1)*AA.sc));renderer.setSize(W,H,false);camera.aspect=W/H;camera.updateProjectionMatrix();}
addEventListener('resize',resize);resize();
let last=performance.now();
function frame(now){const dt=Math.min(.05,(now-last)/1000);last=now;
  if(st.auto)st.hour=(st.hour+dt*24/150)%24;
  const tw=WX[st.wk];for(const k in st.w)st.w[k]=lerp(st.w[k],tw[k],Math.min(1,dt*.9));
  step(dt);palette(dt);updRain(dt,pos.x,pos.y);hud(dt);
  renderer.render(scene,camera);requestAnimationFrame(frame);}
requestAnimationFrame(frame);
window.__ready=true;
})();
