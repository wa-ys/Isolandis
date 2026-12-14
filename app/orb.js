const dot=document.querySelector('button')
let down,moved
dot.onpointerdown=e=>{down=e;moved=false;dot.setPointerCapture(e.pointerId)}
dot.onpointermove=e=>{
 if(!down)return
 const x=e.screenX-down.screenX,y=e.screenY-down.screenY
 if(moved||Math.hypot(x,y)>4){moved=true;window.isle.send('move',{x,y});down=e}
}
dot.onpointerup=()=>{down=null}
dot.onclick=e=>{if(!moved||!e.detail)window.isle.send('menu')}
