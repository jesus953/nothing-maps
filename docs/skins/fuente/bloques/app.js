(()=>{
"use strict";
/*{{AA_JS}}*/
const $=id=>document.getElementById(id);
const hash=(i,j,s=0)=>{let h=Math.imul(i*374761393+j*668265263+s*1274126177,1274126177);h=(h^(h>>>13))>>>0;h=Math.imul(h,1103515245)>>>0;h=(h^(h>>>16))>>>0;return h/4294967296;};
const clamp=(x,a,b)=>Math.min(b,Math.max(a,x));
const lerp=(a,b,t)=>a+(b-a)*t;
const sstep=(a,b,x)=>{const t=clamp((x-a)/(b-a),0,1);return t*t*(3-2*t);};
function vnoise(x,y,s){const xi=Math.floor(x),yi=Math.floor(y),xf=x-xi,yf=y-yi,u=xf*xf*(3-2*xf),v=yf*yf*(3-2*yf);
  return lerp(lerp(hash(xi,yi,s),hash(xi+1,yi,s),u),lerp(hash(xi,yi+1,s),hash(xi+1,yi+1,s),u),v);}
const fbm=(x,y,s)=>vnoise(x,y,s)*.6+vnoise(x*2.13,y*2.13,s+1)*.28+vnoise(x*4.37,y*4.37,s+2)*.12;

/* ============ MUNDO (coordenadas en bloques; 1 bloque = 3 m) ============ */
const N=192,OFF=N/2,SH=32,M=3,PPU=8,LP=4,TEX=N*PPU;
const sh=p=>p.map(([x,y])=>[x+SH,y+SH]);
const ROADS=[
  {n:'Calle Mayor',w:1.5,p:sh([[6,134],[14,122],[46,78],[70,45],[100,4],[106,-4]]),major:1},
  {n:'Avenida del Prado',w:1.35,p:sh([[-30,84],[-2,82],[46,78],[90,78],[130,74],[160,72]]),major:1},
  {n:'Calle Aldeanos',w:1.35,p:sh([[90,160],[90,78],[90,34],[92,-2],[93,-30]]),major:1},
  {n:'Calle del Olmo',w:1.2,p:sh([[-30,34],[-2,34],[62,34],[90,34],[130,36],[160,37]]),major:1},
  {n:'Calle Esmeralda',w:1.0,p:sh([[62,62],[62,34],[62,8]])},
];
{const pts=[];for(let x=-30;x<=160;x+=4)pts.push([x,104+4*Math.sin(x*.07)]);ROADS.push({n:'Paseo del Río',w:1.0,p:sh(pts)});}
const riverCx=y=>{const yy=y-SH;return SH+22+7*Math.sin(yy*.065)+2*Math.sin(yy*.21)-Math.max(0,yy-60)*.9;};
const riverHw=y=>3.4+1.1*Math.sin((y-SH)*.13);
const LAKE=[108+SH,114+SH];
function water(x,y){
  if(Math.abs(x-riverCx(y))<riverHw(y))return true;
  const dx=x-LAKE[0],dy=y-LAKE[1],a=Math.atan2(dy,dx);
  return Math.hypot(dx,dy)<8+2.5*Math.sin(a*3+1)+1.5*Math.sin(a*5);
}
const RAILY=56+SH,RAILX0=36+SH;
const isRail=(x,y)=>x>=RAILX0&&Math.abs(y-RAILY)<.95;
// calles residenciales
for(let gx=-4;gx<N;gx+=11)for(let gy=-4;gy<N;gy+=11){
  const segs=[[[gx,gy],[gx,gy+11]],[[gx,gy],[gx+11,gy]]];
  segs.forEach((s,q)=>{
    if(hash(gx,gy,20+q)>.5)return;
    const [a,b]=s,m=[(a[0]+b[0])/2,(a[1]+b[1])/2];
    if(water(...a)||water(...b)||water(...m))return;
    ROADS.push({w:.8,p:[a,b]});
  });
}
// segmentos + cubos espaciales
const SEG=[];ROADS.forEach((r,ri)=>{for(let k=0;k<r.p.length-1;k++)SEG.push({a:r.p[k],b:r.p[k+1],w:r.w,ri});});
const BK=8,BN=Math.ceil(N/BK)+1,BUCK=Array.from({length:BN*BN},()=>[]);
SEG.forEach((s,si)=>{
  const x0=Math.min(s.a[0],s.b[0])-3,x1=Math.max(s.a[0],s.b[0])+3,y0=Math.min(s.a[1],s.b[1])-3,y1=Math.max(s.a[1],s.b[1])+3;
  for(let bx=Math.max(0,Math.floor(x0/BK));bx<=Math.min(BN-1,Math.floor(x1/BK));bx++)
    for(let by=Math.max(0,Math.floor(y0/BK));by<=Math.min(BN-1,Math.floor(y1/BK));by++)BUCK[bx+by*BN].push(si);
});
function roadD(x,y){
  const b=BUCK[clamp(Math.floor(x/BK),0,BN-1)+clamp(Math.floor(y/BK),0,BN-1)*BN];
  let best=99,ri=-1;
  for(const si of b){const s=SEG[si],ax=s.a[0],ay=s.a[1],dx=s.b[0]-ax,dy=s.b[1]-ay;
    const t=clamp(((x-ax)*dx+(y-ay)*dy)/(dx*dx+dy*dy),0,1);const d=Math.hypot(x-ax-dx*t,y-ay-dy*t)-s.w;
    if(d<best){best=d;ri=s.ri;}}
  return [best,ri];
}

/* ============ TEXTURA DEL SUELO ============ */
const gcv=document.createElement('canvas');gcv.width=gcv.height=TEX;
const gx=gcv.getContext('2d');
const img=gx.createImageData(TEX,TEX),D=img.data;
const G=N*LP,ST=PPU/LP;
for(let py=0;py<G;py++)for(let px=0;px<G;px++){
  const x=(px+.5)/LP,y=(py+.5)/LP,n=hash(px,py,1);
  let r,g,b;
  const [rd]=roadD(x,y),wt=water(x,y),rl=isRail(x,y);
  if(rd<0){
    const f=.92+.14*n; r=144*f;g=147*f;b=152*f;
    if(rd>-.26){r*=.82;g*=.82;b*=.84;}
    if(wt&&rd>-.3){r=110;g=92;b=70;}
    if(rl&&Math.abs(Math.abs(y-RAILY)-.42)<.13){r=r*.6+60;g=g*.6+60;b=b*.6+62;}
  }else if(rl){
    const ay=Math.abs(y-RAILY);
    if(Math.abs(ay-.42)<.13){const f=.9+.2*n;r=176*f;g=176*f;b=182*f;}
    else if(px%3===0&&ay<.78){r=108;g=74;b=46;}
    else{const f=.85+.25*n;r=120*f;g=113*f;b=104*f;}
  }else if(wt){
    const f=.88+.2*n;r=50*f;g=82*f;b=214*f;
    if(hash(px>>1,py>>1,3)>.86){r+=18;g+=28;b+=24;}
  }else{
    const pd=fbm(x*.05,y*.05,9),fo=fbm(x*.045,y*.045,17),dt=fbm(x*.09,y*.09,31);
    let br=119,bg=201,bb=52;
    if(fo>.66){br=60;bg=128;bb=38;}else if(pd>.63){br=92;bg=170;bb=44;}
    if(dt>.74){br=140;bg=106;bb=64;}
    const f=.86+.24*n+(hash(px>>2,py>>2,7)-.5)*.08;r=br*f;g=bg*f;b=bb*f;
  }
  for(let oy=0;oy<ST;oy++)for(let ox=0;ox<ST;ox++){const o=((py*ST+oy)*TEX+px*ST+ox)*4;D[o]=r;D[o+1]=g;D[o+2]=b;D[o+3]=255;}
}
gx.putImageData(img,0,0);
// nombres de calles sobre el asfalto
gx.textAlign='center';gx.textBaseline='middle';
ROADS.forEach(r=>{
  if(!r.n)return;
  let best=null,bl=0;
  for(let k=0;k<r.p.length-1;k++){const l=Math.hypot(r.p[k+1][0]-r.p[k][0],r.p[k+1][1]-r.p[k][1]);if(l>bl){bl=l;best=k;}}
  const reps=r.p.length>10?[.2,.5,.8].map(f=>Math.floor(f*(r.p.length-1))):[best];
  reps.forEach(k=>{
    const a=r.p[k],b=r.p[k+1];let ang=Math.atan2(b[1]-a[1],b[0]-a[0]);
    if(ang>Math.PI/2)ang-=Math.PI;if(ang<-Math.PI/2)ang+=Math.PI;
    const fs=Math.round(r.w*9.5);gx.font=`800 ${fs}px -apple-system,Inter,Segoe UI,Roboto,sans-serif`;
    const t=r.n.toUpperCase();
    const cx=(a[0]+b[0])/2*PPU,cy=(a[1]+b[1])/2*PPU;
    gx.save();gx.translate(cx,cy);gx.rotate(ang);
    gx.lineWidth=3;gx.strokeStyle='rgba(60,62,66,.85)';gx.strokeText(t,0,1);
    gx.fillStyle='rgba(245,245,245,.95)';gx.fillText(t,0,1);gx.restore();
  });
});

/* ============ RENDER ============ */
const renderer=new THREE.WebGLRenderer({canvas:$('c'),antialias:true,powerPreference:'high-performance'});

renderer.shadowMap.enabled=true;renderer.shadowMap.type=THREE.PCFSoftShadowMap;
const scene=new THREE.Scene();
scene.background=new THREE.Color(0x86c5ff);scene.fog=new THREE.Fog(0x86c5ff,70,200);
const camera=new THREE.PerspectiveCamera(50,1,.3,600);
const hemi=new THREE.HemisphereLight(0xdff0ff,0x6a7a55,.62);scene.add(hemi);
const sun=new THREE.DirectionalLight(0xffffff,.55);
sun.castShadow=true;sun.shadow.mapSize.set(2048,2048);
Object.assign(sun.shadow.camera,{left:-50,right:50,top:50,bottom:-50,near:1,far:300});sun.shadow.bias=-.0008;
scene.add(sun,sun.target);

const U={uSnow:{value:0},uWet:{value:0}};
function patch(m,kind){
  m.onBeforeCompile=sh=>{
    sh.uniforms.uSnow=U.uSnow;sh.uniforms.uWet=U.uWet;
    sh.vertexShader='varying float vUp;\n'+sh.vertexShader.replace('#include <begin_vertex>','#include <begin_vertex>\nvUp=normal.y;');
    sh.fragmentShader='uniform float uSnow;uniform float uWet;varying float vUp;\n'+sh.fragmentShader.replace('#include <map_fragment>',
     '#include <map_fragment>\n'+(kind==='ground'
      ?'float grassy=clamp((diffuseColor.g-max(diffuseColor.r,diffuseColor.b))*5.0,0.,1.);float wat=clamp((diffuseColor.b-diffuseColor.g)*4.0,0.,1.);diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.94,.96,1.),uSnow*(.3+.65*grassy)*(1.-wat*.7));diffuseColor.rgb*=1.-uWet*.25*(1.-grassy);'
      :'float top=step(.5,vUp);diffuseColor.rgb=mix(diffuseColor.rgb,vec3(.95,.97,1.),uSnow*top*.88);diffuseColor.rgb*=1.-uWet*.12;'));
  };
  m.customProgramCacheKey=()=>'patch-'+kind;
  return m;
}
const gTex=new THREE.CanvasTexture(gcv);
gTex.magFilter=THREE.NearestFilter;gTex.minFilter=THREE.LinearMipmapLinearFilter;gTex.anisotropy=renderer.capabilities.getMaxAnisotropy();
const groundM=patch(new THREE.MeshLambertMaterial({map:gTex}),'ground');
const ground=new THREE.Mesh(new THREE.PlaneGeometry(N,N),groundM);ground.rotation.x=-Math.PI/2;ground.receiveShadow=true;scene.add(ground);
const farM=patch(new THREE.MeshLambertMaterial({color:0x6db631}),'ground');
const far=new THREE.Mesh(new THREE.PlaneGeometry(1600,1600),farM);far.rotation.x=-Math.PI/2;far.position.y=-.03;scene.add(far);

// texturas de bloque 16x16
function blockTex(draw){const c=document.createElement('canvas');c.width=c.height=16;const x=c.getContext('2d');draw(x);
  const t=new THREE.CanvasTexture(c);t.magFilter=THREE.NearestFilter;t.minFilter=THREE.LinearMipmapLinearFilter;t.wrapS=t.wrapT=THREE.RepeatWrapping;return t;}
const px=(x,i,j,r,g,b)=>{x.fillStyle=`rgb(${r|0},${g|0},${b|0})`;x.fillRect(i,j,1,1);};
const planks=blockTex(x=>{for(let j=0;j<16;j++)for(let i=0;i<16;i++){const row=j>>2,line=(j&3)===3,joint=(i===((row*5+3)&15));
  const f=.9+hash(i,j,40)*.18-(row&1)*.05;let r=236*f,g=176*f,b=88*f;if(line||joint){r*=.7;g*=.66;b*=.6;}px(x,i,j,r,g,b);}});
const roofT=blockTex(x=>{for(let j=0;j<16;j++)for(let i=0;i<16;i++){const line=(j&3)===3;const f=.88+hash(i,j,41)*.2;let r=196*f,g=132*f,b=64*f;if(line){r*=.7;g*=.66;b*=.6;}px(x,i,j,r,g,b);}});
const stone=blockTex(x=>{for(let j=0;j<16;j++)for(let i=0;i<16;i++){const f=.84+hash(i,j,42)*.3;let r=150*f,g=164*f,b=184*f;if(hash(i>>1,j>>1,43)>.8){r*=.82;g*=.82;b*=.82;}px(x,i,j,r,g,b);}});
const leaves=blockTex(x=>{for(let j=0;j<16;j++)for(let i=0;i<16;i++){const h=hash(i,j,44);const f=h>.82?.55:.85+h*.3;px(x,i,j,52*f,118*f,36*f);}});

// constructor de cajas fusionadas
function Batch(){this.p=[];this.n=[];this.u=[];this.c=[];}
Batch.prototype.box=function(x0,y0,z0,x1,y1,z1,col){
  const F=[
    [[x0,y1,z1],[x1,y1,z1],[x1,y1,z0],[x0,y1,z0],[0,1,0],'xz'],
    [[x1,y0,z1],[x1,y0,z0],[x1,y1,z0],[x1,y1,z1],[1,0,0],'zy'],
    [[x0,y0,z0],[x0,y0,z1],[x0,y1,z1],[x0,y1,z0],[-1,0,0],'zy'],
    [[x0,y0,z1],[x1,y0,z1],[x1,y1,z1],[x0,y1,z1],[0,0,1],'xy'],
    [[x1,y0,z0],[x0,y0,z0],[x0,y1,z0],[x1,y1,z0],[0,0,-1],'xy']];
  for(const [a,b,c,d,nn,uv] of F){
    for(const v of [a,b,c,a,c,d]){
      this.p.push(...v);this.n.push(...nn);this.c.push(col.r,col.g,col.b);
      this.u.push(uv==='xz'?v[0]:uv==='zy'?v[2]:v[0],uv==='xz'?-v[2]:v[1]);
    }
  }
};
Batch.prototype.mesh=function(map){
  const g=new THREE.BufferGeometry();
  g.setAttribute('position',new THREE.Float32BufferAttribute(this.p,3));g.setAttribute('normal',new THREE.Float32BufferAttribute(this.n,3));
  g.setAttribute('uv',new THREE.Float32BufferAttribute(this.u,2));g.setAttribute('color',new THREE.Float32BufferAttribute(this.c,3));
  const m=new THREE.Mesh(g,patch(new THREE.MeshLambertMaterial({map,vertexColors:true}),'b'));m.castShadow=m.receiveShadow=true;return m;
};
const BP=new Batch(),BR=new Batch(),BS=new Batch(),BL=new Batch();

// celdas edificables
const CELLD=new Float32Array(N*N),CELLMAJ=new Uint8Array(N*N),OCC=new Uint8Array(N*N);
for(let j=0;j<N;j++)for(let i=0;i<N;i++){const [d,ri]=roadD(i+.5,j+.5);CELLD[i+j*N]=d;CELLMAJ[i+j*N]=ri>=0&&ROADS[ri].major?1:0;
  if(water(i+.5,j+.5)||Math.abs(j+.5-RAILY)<2.2&&i+.5>=RAILX0-1||d<.35)OCC[i+j*N]=1;}
const W=(i)=>i-OFF;
const col=new THREE.Color();
const order=[];for(let k=0;k<N*N;k++)order.push(k);
for(let k=order.length-1;k>0;k--){const r=Math.floor(hash(k,5,77)*(k+1));[order[k],order[r]]=[order[r],order[k]];}
function fits(i,j,w,h){if(i<1||j<1||i+w>=N-1||j+h>=N-1)return false;
  for(let y=j;y<j+h;y++)for(let x=i;x<i+w;x++){const c=x+y*N;if(OCC[c]||CELLD[c]>6)return false;}return true;}
function occupy(i,j,w,h,m){for(let y=j-m;y<j+h+m;y++)for(let x=i-m;x<i+w+m;x++)if(x>=0&&y>=0&&x<N&&y<N)OCC[x+y*N]=1;}
let nB=0;
for(const c of order){
  const i=c%N,j=(c/N)|0;if(OCC[c])continue;
  const d=CELLD[c];if(d>5)continue;
  const dc=Math.hypot(i-(70+SH),j-(70+SH)),r=hash(i,j,81);
  let kind,w,h;
  if((CELLMAJ[c]&&d<2.2&&r<.5)||(dc<55&&r>.72)){kind='stone';w=3+Math.floor(hash(i,j,82)*3);h=3+Math.floor(hash(i,j,83)*3);}
  else if(r<.06){kind='lot';w=4+Math.floor(hash(i,j,84)*3);h=5+Math.floor(hash(i,j,85)*3);}
  else if(r>.8){kind='gray';w=2+Math.floor(hash(i,j,86)*2);h=2+Math.floor(hash(i,j,87)*2);}
  else{kind='house';w=2+Math.floor(hash(i,j,86)*2);h=2+Math.floor(hash(i,j,87)*2);}
  if(!fits(i,j,w,h)){if(fits(i,j,2,2)){if(kind==='lot')kind='house';w=h=2;}else continue;}
  occupy(i,j,w,h,hash(i,j,88)<.6?1:0);nB++;
  const x0=W(i)+.08,z0=W(j)+.08,x1=W(i+w)-.08,z1=W(j+h)-.08,v=.9+hash(i,j,89)*.2;
  if(kind==='house'){
    const hh=.55+hash(i,j,90)*.3;col.setRGB(v,v*.97,v*.95);BP.box(x0,0,z0,x1,hh,z1,col);
    col.setRGB(v,v,v);BR.box(x0+.3,hh,z0+.3,x1-.3,hh+.32,z1-.3,col);
  }else if(kind==='gray'){
    const hh=.6+hash(i,j,90)*.25;col.setRGB(v,v,v);BS.box(x0,0,z0,x1,hh,z1,col);col.setRGB(v*.9,v*.9,v*.9);BS.box(x0+.3,hh,z0+.3,x1-.3,hh+.25,z1-.3,col);
  }else if(kind==='stone'){
    const hh=.85+(dc<45?hash(i,j,91)*.9:0);col.setRGB(v,v,v);BS.box(x0,0,z0,x1,hh,z1,col);
    if(hash(i,j,92)<.5){col.setRGB(v*.85,v*.85,v*.85);BS.box(x0+.6,hh,z0+.6,Math.min(x1-.6,x0+1.6),hh+.3,Math.min(z1-.6,z0+1.4),col);}
  }else{const hh=.32;col.setRGB(v*1.02,v*.92,v*.8);BP.box(x0,0,z0,x1,hh,z1,col);}
}
// árboles
for(let j=1;j<N-1;j++)for(let i=1;i<N-1;i++){
  const c=i+j*N;if(OCC[c]||CELLD[c]<1)continue;
  const fo=fbm((i+.5)*.045,(j+.5)*.045,17);
  if((fo>.66&&hash(i,j,95)<.42)||hash(i,j,96)<.018){
    const v=.85+hash(i,j,97)*.3,hh=.7+hash(i,j,98)*.6;col.setRGB(v,v,v);
    BL.box(W(i)+.1,0,W(j)+.1,W(i+1)-.1,hh,W(j+1)-.1,col);OCC[c]=1;
  }
}
scene.add(BP.mesh(planks),BR.mesh(roofT),BS.mesh(stone),BL.mesh(leaves));

/* ============ RUTA ============ */
const RWP=sh([[14,122],[46,78],[90,78],[90,34],[62,34],[62,14]]);
const RNAMES=['Calle Mayor','Avenida del Prado','Calle Aldeanos','Calle del Olmo','Calle Esmeralda'];
const PATH=[],TURNS=[];
{
  const V=RWP.map(p=>new THREE.Vector2(p[0]-OFF,p[1]-OFF));
  PATH.push(V[0].clone());
  for(let k=1;k<V.length-1;k++){
    const A=V[k-1],B=V[k],C=V[k+1],d1=B.clone().sub(A).normalize(),d2=C.clone().sub(B).normalize();
    const r=Math.min(2.6,A.distanceTo(B)/2,B.distanceTo(C)/2),P1=B.clone().addScaledVector(d1,-r),P2=B.clone().addScaledVector(d2,r);
    const cross=d1.x*d2.y-d1.y*d2.x;
    TURNS.push({k,dir:cross>0?'right':'left',street:RNAMES[k],at:PATH.length+4});
    for(let q=0;q<=8;q++){const t=q/8,a=1-t;PATH.push(new THREE.Vector2(a*a*P1.x+2*a*t*B.x+t*t*P2.x,a*a*P1.y+2*a*t*B.y+t*t*P2.y));}
  }
  PATH.push(V[V.length-1].clone());
}
const PS=[0];for(let k=1;k<PATH.length;k++)PS.push(PS[k-1]+PATH[k].distanceTo(PATH[k-1]));
const L=PS[PS.length-1];
TURNS.forEach(t=>t.s=PS[t.at]);TURNS.push({dir:'arrive',street:'Tu destino',s:L});
let S_RAIL=-999;
for(let k=1;k<PATH.length;k++){const a=PATH[k-1],b=PATH[k],ry=RAILY-OFF;if((a.y-ry)*(b.y-ry)<0){S_RAIL=PS[k-1]+Math.abs(ry-a.y)/Math.abs(b.y-a.y)*(PS[k]-PS[k-1]);}}
function posAt(s,out){s=clamp(s,0,L);let lo=0,hi=PS.length-1;while(hi-lo>1){const m=(lo+hi)>>1;if(PS[m]<s)lo=m;else hi=m;}
  const t=(s-PS[lo])/Math.max(1e-6,PS[hi]-PS[lo]);return out.set(lerp(PATH[lo].x,PATH[hi].x,t),lerp(PATH[lo].y,PATH[hi].y,t));}
function ribbon(hw,y){
  const pos=[],sA=[],idx=[];
  for(let k=0;k<PATH.length;k++){
    const a=PATH[Math.max(0,k-1)],b=PATH[Math.min(PATH.length-1,k+1)];
    const t=b.clone().sub(a).normalize(),n=new THREE.Vector2(-t.y,t.x);
    pos.push(PATH[k].x+n.x*hw,y,PATH[k].y+n.y*hw,PATH[k].x-n.x*hw,y,PATH[k].y-n.y*hw);sA.push(PS[k],PS[k]);
    if(k>0){const o=(k-1)*2;idx.push(o,o+1,o+2,o+1,o+3,o+2);}
  }
  const g=new THREE.BufferGeometry();g.setAttribute('position',new THREE.Float32BufferAttribute(pos,3));g.setAttribute('aS',new THREE.Float32BufferAttribute(sA,1));g.setIndex(idx);return g;
}
const routeU={uCar:{value:0},uPulse:{value:1}};
function routeMat(color,base){
  return new THREE.ShaderMaterial({uniforms:{uCar:routeU.uCar,uPulse:routeU.uPulse,uCol:{value:new THREE.Color(color)},uBase:{value:base}},
    vertexShader:'attribute float aS;varying float vS;void main(){vS=aS;gl_Position=projectionMatrix*modelViewMatrix*vec4(position,1.);}',
    fragmentShader:'uniform float uCar;uniform float uPulse;uniform vec3 uCol;uniform float uBase;varying float vS;void main(){if(vS<uCar-.3)discard;gl_FragColor=vec4(uCol*mix(uBase,1.,uPulse),1.);}',
    side:THREE.DoubleSide,polygonOffset:true,polygonOffsetFactor:-2});
}
const rOut=new THREE.Mesh(ribbon(.46,.05),routeMat(0x7a0d0d,1));
const rIn=new THREE.Mesh(ribbon(.3,.07),routeMat(0xff2626,.78));
scene.add(rOut,rIn);

// flecha del coche
const car=new THREE.Group();
{
  const s=new THREE.Shape();s.moveTo(0,1.25);s.lineTo(.9,-.85);s.quadraticCurveTo(0,-.35,-.9,-.85);s.closePath();
  const g=new THREE.ExtrudeGeometry(s,{depth:.28,bevelEnabled:true,bevelThickness:.06,bevelSize:.06,bevelSegments:2});g.rotateX(Math.PI/2);
  const a=new THREE.Mesh(g,new THREE.MeshLambertMaterial({color:0xffffff,emissive:0x333333}));a.position.y=.75;a.castShadow=true;
  const o=new THREE.Mesh(g,new THREE.MeshBasicMaterial({color:0x2a2a2a}));o.scale.set(1.18,.6,1.18);o.position.set(0,.62,.05);
  const sc=document.createElement('canvas');sc.width=sc.height=64;const sx=sc.getContext('2d');const gr=sx.createRadialGradient(32,32,2,32,32,30);gr.addColorStop(0,'rgba(0,0,0,.45)');gr.addColorStop(1,'rgba(0,0,0,0)');sx.fillStyle=gr;sx.fillRect(0,0,64,64);
  const shd=new THREE.Mesh(new THREE.PlaneGeometry(3.2,3.2),new THREE.MeshBasicMaterial({map:new THREE.CanvasTexture(sc),transparent:true,depthWrite:false}));shd.rotation.x=-Math.PI/2;shd.position.y=.09;
  car.add(shd,o,a);
}
scene.add(car);

/* ============ POI PIXELADOS ============ */
function pixIcon(rows,pal){const c=document.createElement('canvas');c.width=c.height=16;const x=c.getContext('2d');
  rows.forEach((r,j)=>[...r].forEach((ch,i)=>{if(ch!=='.'){x.fillStyle=pal[ch];x.fillRect(i,j,1,1);}}));
  const t=new THREE.CanvasTexture(c);t.magFilter=t.minFilter=THREE.NearestFilter;return t;}
const ICONS={
 pin:pixIcon(['.....kkkkk......','....krrrrrk.....','...krrrrrrrk....','..krrrwwwrrrk...','..krrwwwwwrrk...','..krrwwwwwrrk...','..krrrwwwrrrk...','...krrrrrrrk....','...krrrrrrrk....','....krrrrrk.....','.....krrrk......','.....krrrk......','......krk.......','......krk.......','.......k........','................'],{k:'#3a0808',r:'#e3262b',w:'#ffffff'}),
 chest:pixIcon(['................','..kkkkkkkkkkkk..','.kbbbbbbbbbbbbk.','.kbBBBBBBBBBBbk.','.kbBBBBBBBBBBbk.','.kkkkkkyykkkkkk.','.kbbbbbyybbbbbk.','.kbBBBBkkBBBBbk.','.kbBBBBBBBBBBbk.','.kbBBBBBBBBBBbk.','.kbBBBBBBBBBBbk.','.kbbbbbbbbbbbbk.','.kkkkkkkkkkkkkk.','................','................','................'],{k:'#2b1a08',b:'#8a5a22',B:'#b77b33',y:'#f2c94c'}),
 donut:pixIcon(['................','.....pppppp.....','...ppppppppPp...','..pppPppppppppp.','..ppppp..pppPpp.','.pPpp......pppp.','.pppp......pppp.','.ppPp......pPpp.','.pppp......pppp.','..pppp....ppppp.','..ppPpppppppPp..','...pppppppppp...','.....dddddd.....','................','................','................'],{p:'#f28bb6',P:'#ffffff',d:'#9a5b2a'}),
 burger:pixIcon(['................','....bbbbbbbb....','..bbbbwbbbwbbb..','.bbwbbbbbbbbbbb.','.bbbbbbbbbbwbbb.','.gggggggggggggg.','.mmmmmmmmmmmmmm.','.mmmmmmmmmmmmmm.','.cccccccccccccc.','.bbbbbbbbbbbbbb.','..bbbbbbbbbbbb..','................','................','................','................','................'],{b:'#d9952f',w:'#fff3c4',g:'#4ec23a',m:'#6b3a1c',c:'#f5c518'}),
 fire:pixIcon(['................','.....rrrrrr.....','....rrrrrrrr....','...rrwwwwwwrr...','...rrrrrrrrrr...','...rrkkrrkkrr...','...rrkkrrkkrr...','...rrrrrrrrrr...','...rrkkkkkkrr...','...rrkkkkkkrr...','...rrkkkkkkrr...','...rrrrrrrrrr...','................','................','................','................'],{r:'#d8312b',w:'#ffffff',k:'#5a1210'}),
 cart:pixIcon(['................','.kk.............','..k.............','..kggggggggggk..','..kgGgGgGgGgGk..','..kggggggggggk..','...kgGgGgGgGk...','...kggggggggk...','....kkkkkkkk....','....k......k....','...kk.....kk....','...kk.....kk....','................','................','................','................'],{k:'#1d2a1d',g:'#3fbf5f',G:'#d8ffd8'})
};
function textSprite(t,size){const c=document.createElement('canvas');const ctx=c.getContext('2d');ctx.font=`700 ${size}px -apple-system,Inter,Segoe UI,Roboto,sans-serif`;
  const w=Math.ceil(ctx.measureText(t).width)+16;c.width=w;c.height=size+14;ctx.font=`700 ${size}px -apple-system,Inter,Segoe UI,Roboto,sans-serif`;
  ctx.textAlign='center';ctx.textBaseline='middle';ctx.lineWidth=5;ctx.strokeStyle='rgba(0,0,0,.75)';ctx.strokeText(t,w/2,c.height/2);ctx.fillStyle='#fff';ctx.fillText(t,w/2,c.height/2);
  const tx=new THREE.CanvasTexture(c);tx.minFilter=THREE.LinearFilter;const s=new THREE.Sprite(new THREE.SpriteMaterial({map:tx,transparent:true,depthWrite:false}));
  s.scale.set(w/c.height*1.05,1.05,1);return s;}
const POIS=[
  [36,94,'donut','Café Aldeano'],[54,70,'chest','Tienda Bloque'],[98,88,'fire','Bomberos'],[96,58,'burger','Hamburguesería Creeper'],
  [80,28,'cart','Mercado Esmeralda'],[70,40,'chest','Farmacia Pocion'],[26,110,'burger','Asador del Nether'],[100,40,'donut','Pastelería Lana']
];
const poiObjs=[];
POIS.forEach(([x,y,ic,name],k)=>{
  const g=new THREE.Group();g.position.set(x+SH-OFF,0,y+SH-OFF);
  const s=new THREE.Sprite(new THREE.SpriteMaterial({map:ICONS[ic],transparent:true}));s.scale.set(1.9,1.9,1);s.position.y=2.2;
  const t=textSprite(name,30);t.position.y=.9;g.add(s,t);g.userData={s,ph:k};scene.add(g);poiObjs.push(g);
});
const dest=new THREE.Sprite(new THREE.SpriteMaterial({map:ICONS.pin,transparent:true}));dest.scale.set(3.4,3.4,1);
const DP=PATH[PATH.length-1];dest.position.set(DP.x,2.2,DP.y);scene.add(dest);

/* ============ ANTORCHAS ============ */
const TORCH=[];
ROADS.forEach((r,ri)=>{if(!r.n)return;let acc=0,side=1;
  for(let k=0;k<r.p.length-1;k++){const a=r.p[k],b=r.p[k+1],l=Math.hypot(b[0]-a[0],b[1]-a[1]),tx=(b[0]-a[0])/l,ty=(b[1]-a[1])/l;
    for(let d=(7-acc%7);d<l;d+=7){const x=a[0]+tx*d-ty*(r.w+.8)*side,y=a[1]+ty*d+tx*(r.w+.8)*side;side=-side;
      if(x<1||y<1||x>N-1||y>N-1||water(x,y))continue;const c=Math.floor(x)+Math.floor(y)*N;if(OCC[c]&&roadD(x,y)[0]>0.6)continue;TORCH.push([x-OFF,y-OFF]);}
    acc+=l;}
});
const postM=new THREE.MeshLambertMaterial({color:0x5b3b1e}),headM=new THREE.MeshBasicMaterial({color:0x8a6a2a});
const posts=new THREE.InstancedMesh(new THREE.BoxGeometry(.16,.8,.16),postM,TORCH.length),heads=new THREE.InstancedMesh(new THREE.BoxGeometry(.24,.24,.24),headM,TORCH.length);
const dum=new THREE.Object3D();
TORCH.forEach(([x,z],k)=>{dum.position.set(x,.4,z);dum.updateMatrix();posts.setMatrixAt(k,dum.matrix);dum.position.y=.9;dum.updateMatrix();heads.setMatrixAt(k,dum.matrix);});
scene.add(posts,heads);
const glowC=document.createElement('canvas');glowC.width=glowC.height=64;{const x=glowC.getContext('2d'),gr=x.createRadialGradient(32,32,0,32,32,32);gr.addColorStop(0,'rgba(255,214,120,1)');gr.addColorStop(.35,'rgba(255,170,60,.45)');gr.addColorStop(1,'rgba(255,150,40,0)');x.fillStyle=gr;x.fillRect(0,0,64,64);}
const glowG=new THREE.BufferGeometry();glowG.setAttribute('position',new THREE.Float32BufferAttribute(TORCH.flatMap(([x,z])=>[x,.95,z]),3));
const glowM=new THREE.PointsMaterial({map:new THREE.CanvasTexture(glowC),size:4.2,sizeAttenuation:true,transparent:true,opacity:0,blending:THREE.AdditiveBlending,depthWrite:false});
scene.add(new THREE.Points(glowG,glowM));

/* ============ CIELO / CLIMA ============ */
const box=new THREE.BoxGeometry(1,1,1);
const clouds=[],cloudMat=new THREE.MeshBasicMaterial({color:0xffffff,transparent:true,opacity:.9});
for(let k=0;k<22;k++){const g=new THREE.Group(),n=3+Math.floor(hash(k,1,60)*4);
  for(let q=0;q<n;q++){const m=new THREE.Mesh(box,cloudMat);m.scale.set(6+hash(k,q,61)*8,1.6,5+hash(k,q,62)*6);m.position.set(q*6-n*3,hash(k,q,63),hash(k,q,64)*5-2.5);g.add(m);}
  g.position.set((hash(k,2,60)-.5)*300,30+hash(k,3,60)*8,(hash(k,4,60)-.5)*300);scene.add(g);clouds.push(g);}
const starG=new THREE.BufferGeometry(),sp=[];
for(let k=0;k<600;k++){const a=hash(k,1,70)*Math.PI*2,e=Math.acos(1-hash(k,2,70));sp.push(Math.sin(e)*Math.cos(a)*240,Math.cos(e)*216+10,Math.sin(e)*Math.sin(a)*240);}
starG.setAttribute('position',new THREE.Float32BufferAttribute(sp,3));
const starM=new THREE.PointsMaterial({color:0xffffff,size:2,sizeAttenuation:false,transparent:true,opacity:0,fog:false,depthWrite:false});
const stars=new THREE.Points(starG,starM);scene.add(stars);
const sunM=new THREE.Mesh(new THREE.PlaneGeometry(26,26),new THREE.MeshBasicMaterial({color:0xfff3a0,fog:false,transparent:true}));
const moonM=new THREE.Mesh(new THREE.PlaneGeometry(20,20),new THREE.MeshBasicMaterial({color:0xe8ecff,fog:false,transparent:true}));scene.add(sunM,moonM);
const PN=2000,drop=new Float32Array(PN*3),dv=new Float32Array(PN),rp=new Float32Array(PN*6),snp=new Float32Array(PN*3);
for(let k=0;k<PN;k++){drop[k*3]=(Math.random()-.5)*80;drop[k*3+1]=Math.random()*30;drop[k*3+2]=(Math.random()-.5)*80;dv[k]=.7+Math.random()*.5;}
const rainG=new THREE.BufferGeometry();rainG.setAttribute('position',new THREE.BufferAttribute(rp,3));
const rainM=new THREE.LineBasicMaterial({color:0xb4cdff,transparent:true,opacity:.5});const rain=new THREE.LineSegments(rainG,rainM);rain.frustumCulled=false;scene.add(rain);
const snowG=new THREE.BufferGeometry();snowG.setAttribute('position',new THREE.BufferAttribute(snp,3));
const snow=new THREE.Points(snowG,new THREE.PointsMaterial({color:0xffffff,size:.17,transparent:true,opacity:.95}));snow.frustumCulled=false;scene.add(snow);

const WX={clear:{cloud:.25,rain:0,snow:0,fog:0,storm:0,wet:0,name:'Despejado'},cloudy:{cloud:1,rain:0,snow:0,fog:.12,storm:0,wet:0,name:'Nublado'},
  rain:{cloud:.9,rain:.7,snow:0,fog:.28,storm:0,wet:1,name:'Lluvia'},storm:{cloud:1,rain:1,snow:0,fog:.35,storm:1,wet:1,name:'Tormenta'},
  fog:{cloud:.6,rain:0,snow:0,fog:1,storm:0,wet:.25,name:'Niebla'},snow:{cloud:.85,rain:0,snow:1,fog:.3,storm:0,wet:0,name:'Nieve'}};
const st={hour:10,auto:true,wk:'clear',w:{cloud:.25,rain:0,snow:0,fog:0,storm:0,wet:0},zoom:1,ov:false,drive:true,vmax:1};
const C=c=>new THREE.Color(c);
const cDay=C(0x8ccaff),cNight=C(0x070a18),cDusk=C(0xff8d5a),cWhite=C(0xffffff),cT=new THREE.Color(),cSky=new THREE.Color();
const sunDir=new THREE.Vector3();let flash=0,nightF=0,dl=1;
function updateEnv(dt,t,cx,cz){
  if(st.auto){st.hour=(st.hour+dt*24/180)%24;$('hr').value=st.hour;}
  const tg=WX[st.wk],w=st.w,r=Math.min(1,dt*.8);for(const k in w)w[k]=lerp(w[k],tg[k],r);
  const th=(st.hour-6)/12*Math.PI,alt=Math.sin(th);
  sunDir.set(Math.cos(th)*.85,alt,.45).normalize();
  dl=sstep(-.12,.35,alt);nightF=1-sstep(-.16,.1,alt);
  cSky.copy(cNight).lerp(cDay,dl);const tint=Math.max(0,1-Math.abs(alt)*4)*(alt>-.22?1:0);cSky.lerp(cDusk,tint*.7);
  const gr=.55*dl+.04;cT.setRGB(gr,gr,gr*1.05);cSky.lerp(cT,clamp(w.cloud*.5+w.storm*.3,0,.9));
  flash*=Math.exp(-dt*7);if(w.storm>.5&&Math.random()<dt*.22)flash=1;$('flash').style.opacity=flash*.35;
  scene.background.copy(cSky).lerp(cWhite,flash*.5);
  const fg=.75*dl+.07;cT.setRGB(fg,fg,fg*1.03);scene.fog.color.copy(scene.background).lerp(cT,clamp(w.fog*.8,0,.85));
  scene.fog.near=lerp(70,6,w.fog)-w.rain*10;scene.fog.far=lerp(200,50,w.fog)-w.rain*55-w.snow*40;
  const up=alt>=0,mag=sstep(0,.25,Math.abs(alt)),ck=1-w.cloud*.5-w.storm*.15;
  sun.intensity=((up?.58:.22)*mag)*ck+flash*.6;
  const warm=up?1-Math.min(1,alt*3):0;sun.color.setRGB(1,1,1).lerp(cT.setHex(0xffa060),warm*.75);if(!up)sun.color.setHex(0x8aa4ff);
  const ld=up?sunDir:sunDir.clone().negate();sun.position.set(cx+ld.x*100,Math.max(ld.y,.15)*100,cz+ld.z*100);sun.target.position.set(cx,0,cz);
  hemi.intensity=(.34+.36*dl)*(1+w.cloud*.12)+flash*.8;
  hemi.color.copy(cSky).lerp(cWhite,.45+.2*(1-dl));hemi.groundColor.setHex(0x6a7a55).multiplyScalar(.45+.55*dl);
  const cp=camera.position;sunM.position.copy(cp).addScaledVector(sunDir,210);moonM.position.copy(cp).addScaledVector(sunDir,-210);sunM.lookAt(cp);moonM.lookAt(cp);
  sunM.visible=alt>-.08;moonM.visible=alt<.08;sunM.material.opacity=moonM.material.opacity=clamp(1-w.cloud*1.1,0,1);
  stars.position.copy(cp);starM.opacity=nightF*(1-w.cloud);
  const cc=Math.max(5,Math.round(22*w.cloud)),cb=.24+.76*dl;cloudMat.color.setRGB(cb,cb,cb*1.02).lerp(cT.setRGB(.3,.31,.34).multiplyScalar(.4+.6*dl),w.storm*.8+w.rain*.25);
  clouds.forEach((g,k)=>{g.visible=k<cc;g.position.x+=dt*1.6;if(g.position.x>160)g.position.x=-160;});
  glowM.opacity=nightF*(.9+.1*Math.sin(t*9));headM.color.setRGB(lerp(.55,1,nightF),lerp(.42,.86,nightF),lerp(.17,.45,nightF));
  U.uSnow.value=w.snow;U.uWet.value=w.wet;
  return alt;
}
function updateParticles(dt,cx,cz,speed){
  const nr=Math.floor(PN*st.w.rain),ns=Math.floor(PN*st.w.snow);rain.visible=nr>0;snow.visible=ns>0;
  rainG.setDrawRange(0,nr*2);snowG.setDrawRange(0,ns);const lean=speed*.15,tt=performance.now()*.001;
  for(let k=0;k<Math.max(nr,ns);k++){
    let x=drop[k*3],y=drop[k*3+1],z=drop[k*3+2];
    if(k<nr)y-=dt*(30+dv[k]*12);else{y-=dt*2.2*dv[k];x+=Math.sin(tt+k)*dt*.8;}
    if(y<0||Math.abs(x-cx)>40||Math.abs(z-cz)>40){x=cx+(Math.random()-.5)*80;z=cz+(Math.random()-.5)*80;y=24+Math.random()*8;}
    drop[k*3]=x;drop[k*3+1]=y;drop[k*3+2]=z;
    if(k<nr){rp.set([x,y,z,x,y+1.1,z-lean],k*6);}if(k<ns){snp.set([x,y,z],k*3);}
  }
  rainG.attributes.position.needsUpdate=true;snowG.attributes.position.needsUpdate=true;rainM.opacity=.2+.4*st.w.rain;
}

/* ============ CONDUCCIÓN + CÁMARA ============ */
let s=0,v=0,brk=false,arrived=0,railOk=false,yaw=0;
const pos=new THREE.Vector2(),pos2=new THREE.Vector2();
posAt(0,pos);posAt(3,pos2);yaw=Math.atan2(pos2.x-pos.x,pos2.y-pos.y);
const angD=(a,b)=>{let d=b-a;while(d>Math.PI)d-=2*Math.PI;while(d<-Math.PI)d+=2*Math.PI;return d;};
const nextTurn=()=>TURNS.find(q=>q.s>s+.05)||TURNS[TURNS.length-1];
const nearT=()=>{const t=nextTurn();return t.dir==='arrive'?0:clamp(1-(t.s-s-3)/14,0,1);};
function reset(){s=0;v=0;arrived=0;railOk=false;}
function drive(dt,t){
  if(arrived>0){arrived-=dt;v=0;if(arrived<=0)reset();}
  else{
    let vt=4.6*st.vmax;const nt=nextTurn(),dn=nt.s-s;
    vt=Math.min(vt,nt.dir==='arrive'?Math.max(.6,dn*.55):1.5+dn*.33);
    const dr=S_RAIL-s;if(dr>-2&&dr<12)vt=Math.min(vt,1.7+Math.max(0,dr)*.2);
    brk=vt<v-.25;v+=(vt-v)*Math.min(1,dt*(brk?2.4:1.1));s=Math.min(L,s+v*dt);if(s>=L-.05)arrived=5;
  }
  posAt(s,pos);posAt(Math.min(L,s+2.2),pos2);
  if(pos2.distanceTo(pos)>.05){const ty=Math.atan2(pos2.x-pos.x,pos2.y-pos.y);yaw+=angD(yaw,ty)*Math.min(1,dt*4);}
  car.position.set(pos.x,0,pos.y);car.rotation.y=yaw;
  routeU.uCar.value=s;routeU.uPulse.value=st.drive?(brk?1:.55+.45*nearT()*(.5+.5*Math.sin(t*8))):.6;
  poiObjs.forEach(g=>{g.userData.s.position.y=2.2+Math.sin(t*2.2+g.userData.ph)*.18;});
  dest.position.y=2.4+Math.sin(t*2.4)*.25;
}
let camYaw=yaw;const camP=new THREE.Vector3(),camL=new THREE.Vector3(),tP=new THREE.Vector3(),tL=new THREE.Vector3();
let fov=50,first=true;
function updateCamera(dt){
  if(st.ov){
    let mx=0,mz=0;PATH.forEach(p=>{mx+=p.x;mz+=p.y;});mx/=PATH.length;mz/=PATH.length;
    tP.set(mx,120*st.zoom,mz+45*st.zoom);tL.set(mx,0,mz);
  }else{
    camYaw+=angD(camYaw,yaw)*Math.min(1,dt*2.4);
    const sp=st.drive?v:2.5,z=st.zoom*(1-.22*(st.drive?nearT():0));
    const back=(12+sp*.7)*z,hgt=(22+sp*.9)*z,ahead=7+sp*.6;
    tP.set(pos.x-Math.sin(camYaw)*back,hgt,pos.y-Math.cos(camYaw)*back);tL.set(pos.x+Math.sin(camYaw)*ahead,0,pos.y+Math.cos(camYaw)*ahead);
  }
  const k=first?1:Math.min(1,dt*(st.ov?2:5));first=false;
  camP.lerp(tP,k);camL.lerp(tL,k);camera.position.copy(camP);camera.lookAt(camL);
  const tf=st.ov?45:50+(st.drive?v*1.6:0);fov=lerp(fov,tf,Math.min(1,dt*2));
  if(Math.abs(camera.fov-fov)>.01){camera.fov=fov;camera.updateProjectionMatrix();}
}

/* ============ HUD ============ */
const IC={
  right:'<svg viewBox="0 0 48 48" fill="none" stroke="#fff" stroke-width="5" stroke-linecap="round" stroke-linejoin="round"><path d="M14 42V24a6 6 0 0 1 6-6h16"/><path d="M29 10l8 8-8 8"/></svg>',
  left:'<svg viewBox="0 0 48 48" fill="none" stroke="#fff" stroke-width="5" stroke-linecap="round" stroke-linejoin="round"><path d="M34 42V24a6 6 0 0 0-6-6H12"/><path d="M19 10l-8 8 8 8"/></svg>',
  arrive:'<svg viewBox="0 0 48 48"><path d="M12 44V6" stroke="#fff" stroke-width="4.5" stroke-linecap="round"/><path d="M14 7h24l-5 8 5 8H14z" fill="#fff"/></svg>'
};
let lastIc='';const lastT={};
const setT=(id,t)=>{if(lastT[id]!==t){$(id).textContent=t;lastT[id]=t;}};
const pad=n=>String(n).padStart(2,'0');
const fmtH=h=>pad(Math.floor(h))+':'+pad(Math.floor((h%1)*60));
const fmtD=m=>m>=1000?(m/1000).toFixed(1).replace('.',',')+' km':Math.max(10,Math.round(m/10)*10)+' m';
let hudT=0;
function hud(dt){
  hudT+=dt;if(hudT<.1)return;hudT=0;
  const nt=nextTurn(),dm=(nt.s-s)*M,k=arrived>0?'arrive':nt.dir;
  if(lastIc!==k){$('ticon').innerHTML=IC[k];lastIc=k;}
  if(arrived>0){setT('tdist','Has llegado');setT('tstreet','Calle Esmeralda');}else{setT('tdist',fmtD(dm));setT('tstreet',nt.street);}
  $('turn').classList.toggle('near',dm<60&&nt.dir!=='arrive'&&arrived<=0);
  const dr=(S_RAIL-s)*M,on=!railOk&&dr>-10&&dr<160&&arrived<=0;$('alert').classList.toggle('on',on);if(on)setT('adist',fmtD(Math.max(10,dr)));
  const rem=Math.max(0,(L-s)*M),mins=arrived>0?0:Math.max(1,Math.ceil(rem/11/60)),now=new Date();
  setT('dClk',now.getHours()+':'+pad(now.getMinutes()));
  now.setMinutes(now.getMinutes()+mins);setT('eArr',now.getHours()+':'+pad(now.getMinutes()));setT('eMin',String(mins));setT('eKm',(rem/1000).toFixed(1).replace('.',','));
  setT('cSpd',String(Math.round(v*M*3.6)));
  const zone=Math.hypot(pos.x-(70+SH-OFF),pos.y-(70+SH-OFF))<45?'Centro':'Afueras';
  setT('chip',fmtH(st.hour)+' · '+WX[st.wk].name+' · '+zone);setT('hrv',fmtH(st.hour));
  $('brake').style.opacity=(st.drive&&brk&&v>1)?1:0;
}

/* ============ CONTROLES ============ */
$('bSkin').onclick=()=>$('panel').classList.toggle('on');
$('ov').onclick=()=>{st.ov=!st.ov;$('ov').textContent=st.ov?'Volver a la ruta':'Vista general';};
$('end').onclick=reset;$('aok').onclick=()=>railOk=true;
$('zIn').onclick=()=>st.zoom=clamp(st.zoom*.82,.45,2.4);$('zOut').onclick=()=>st.zoom=clamp(st.zoom*1.22,.45,2.4);
$('hr').oninput=e=>{st.hour=+e.target.value;st.auto=false;$('auto').checked=false;};
$('auto').onchange=e=>st.auto=e.target.checked;
$('spdR').oninput=e=>{st.vmax=+e.target.value;$('sv').textContent=Math.round(50*st.vmax)+' km/h';};
$('drive').onchange=e=>st.drive=e.target.checked;
$('wx').onclick=e=>{const b=e.target.closest('button');if(!b)return;st.wk=b.dataset.w;[...$('wx').children].forEach(x=>x.classList.toggle('on',x===b));};
window.__t={progs:()=>renderer.info.programs.map(p=>p.name+':'+(p.cacheKey||'').slice(-120)),U,set(h,w){st.hour=h;st.auto=false;if(w){st.wk=w;for(const k in WX[w])if(k!=='name')st.w[k]=WX[w][k];}},jump(x){s=x<0?L+x:x;v=2;first=true;},S_RAIL:()=>S_RAIL,L:()=>L,st,nB:()=>nB};

function resize(){AA.fit();const cv=$('c'),w=cv.clientWidth,h=cv.clientHeight;renderer.setPixelRatio(Math.min(2.2,(window.devicePixelRatio||1)*AA.sc));renderer.setSize(w,h,false);camera.aspect=w/h;camera.updateProjectionMatrix();}
addEventListener('resize',resize);resize();
let last=performance.now(),time=0;
function frame(now){const dt=Math.min(.05,(now-last)/1000);last=now;time+=dt;
  drive(dt,time);updateCamera(dt);updateEnv(dt,time,pos.x,pos.y);updateParticles(dt,camera.position.x,camera.position.z,v);hud(dt);
  renderer.render(scene,camera);requestAnimationFrame(frame);}
requestAnimationFrame(frame);
window.__ready=true;
})();
