const dot=document.querySelector('button')
let down,moved
dot.onpointerdown=e=>{down=e;moved=false;dot.setPointerCapture(e.pointerId)}
dot.onpointermove=e=>{
 if(!down)return
 const x=e.screenX-down.screenX,y=e.screenY-down.screenY
 if(moved||Math.hypot(x,y)>4){moved=true;window.isle.send('move',{x,y});down=e}
}
dot.onpointerup=()=>{down=null}
const overlay=document.querySelector('main')
const alt=document.createElement('button'),picker=document.createElement('div')
alt.className='alternates';alt.textContent='Alternative Sites';alt.hidden=true
picker.className='sitePicker';picker.hidden=true
overlay.querySelector('section').append(alt,picker)
alt.onclick=()=>{picker.hidden=!picker.hidden;if(!picker.hidden)picker.querySelector('button')?.focus()}
window.isle.listen(({urls,selected})=>{
 alt.hidden=urls.length<2
 picker.replaceChildren()
 for(const site of urls){
   const b=document.createElement('button')
   b.textContent=(site===selected?'✓  ':'')+site.slice(8)
   b.onclick=()=>toggle(false,site===selected?null:{site})
   picker.append(b)
 }
})
function toggle(open,action){
 picker.hidden=true
 dot.hidden=open;overlay.hidden=!open
 window.isle.send('menu',{open,action})
 if(open)overlay.querySelector('button').focus()
 else dot.focus()
}
dot.onclick=e=>{if(!moved||!e.detail)toggle(true)}
overlay.onclick=e=>{if(e.target===overlay)toggle(false)}
window.onkeydown=e=>{if(e.key==='Escape'&&!overlay.hidden)toggle(false)}
for(const [key,name,x,y,op] of [
 ['switcher','Switch\nProfile',50,18,'profiles'],['reload','Reload',19,38,'reload'],
 ['library','Video\nLibrary',81,39,'videos'],['history','History',50,51,'history'],
 ['download','Downloads',19,70,'download'],['back','Back',81,70,'back'],['home','Home',50,84,'close']
]){
 const b=document.createElement('button')
 b.style.left=x+'%';b.style.top=y+'%'
 const icon=document.createElement(key==='home'?'span':'img')
 if(key==='home')icon.className='glass'
 else{icon.src='../assets/icons/quick_'+key+'.svg';icon.alt=''}
 b.append(icon,name);b.onclick=()=>toggle(false,op)
 overlay.querySelector('section').append(b)
}
window.isle.progress(pct=>{
 dot.style.setProperty('--pct',(pct==null?0:Math.max(1,pct))+'%')
 dot.title=pct==null?'Video menu':'Downloading · '+pct+'%'
})
