/* Escala una pantalla de coche lógica (1280 de ancho) al viewport */
const AA={LW:1280,LH:640,sc:1,fit(){const vw=innerWidth,vh=innerHeight,p=vh>vw;const asp=p?2:Math.min(2.6,Math.max(1.55,vw/vh));
  this.LH=Math.round(this.LW/asp);this.sc=Math.min(vw/this.LW,vh/this.LH);const c=document.getElementById('car');
  c.style.width=this.LW+'px';c.style.height=this.LH+'px';c.style.transform=`translate(-50%,-50%) scale(${this.sc})`;},
  clock(){const d=new Date(),el=document.getElementById('dClk');if(el)el.textContent=d.getHours()+':'+String(d.getMinutes()).padStart(2,'0');}};
AA.fit();AA.clock();setInterval(()=>AA.clock(),10000);
