const $=s=>document.querySelector(s), all=s=>document.querySelectorAll(s)
const send=window.isle.send
let timer
function toast(text){$('#toast').textContent=text;$('#toast').hidden=false;clearTimeout(timer);timer=setTimeout(()=>$('#toast').hidden=true,5000)}
function page(name){
  all('section').forEach(s=>s.hidden=s.id!==name)
  all('nav button').forEach(b=>b.classList.toggle('on',b.dataset.page===name))
  if(name==='demo') preview(false)
}
all('[data-page]').forEach(el=>el.onclick=()=>page(el.dataset.page))
$('#open').onsubmit=async e=>{
  e.preventDefault()
  const raw=$('#url').value
  if($('#remember').checked)await send('save',raw)
  if(!await send('open',raw))return toast('Enter a valid HTTPS website address.')
  $('#url').value='';$('#remember').checked=false
}
$('#add').onclick=()=>{$('output').textContent='';$('#savedUrl').value=$('#url').value;$('dialog').showModal()}
$('#cancel').onclick=()=>$('dialog').close()
$('#save').onsubmit=async e=>{
 e.preventDefault()
 if(await send('save',$('#savedUrl').value))$('dialog').close()
 else $('output').textContent='Enter a valid HTTPS website address.'
}
function render(sites){
 $('#cards').replaceChildren()
 $('#count').textContent=sites.length
 $('#empty').hidden=sites.length>0
 sites.forEach(origin=>{
  const card=document.createElement('div')
  const open=document.createElement('button'),del=document.createElement('button')
  open.textContent=new URL(origin).host
  open.title=origin
  open.onclick=()=>send('open',origin)
  del.textContent='×';del.title='Remove '+origin;del.setAttribute('aria-label',del.title)
  del.onclick=()=>send('remove',origin)
  card.append(open,del);$('#cards').append(card)
 })
}
function preview(on){
 $('.scene').classList.toggle('clean',on)
 $('#on').classList.toggle('on',on);$('#off').classList.toggle('on',!on)
 $('#results').replaceChildren()
 for(const name of ['Video ad','Pop-up','Banner']){
   const row=document.createElement('p'),label=document.createElement('b')
   label.textContent=on?'Hidden':'Visible';label.className=on?'safe':''
   row.append(name,label);$('#results').append(row)
 }
}
$('#on').onclick=()=>preview(true);$('#off').onclick=()=>preview(false)
for(const action of ['close','back','reload','toggle'])$('#'+action).onclick=()=>send(action)
$('#lists').onclick=async()=>{
 $('#lists').disabled=true;$('#lists').textContent='Downloading…'
 const ok=await send('update');$('#lists').disabled=false
 if(!ok){toast('Download failed. Your previous filters are unchanged.');send('state')}
 else toast('Network filters updated.')
}
$('#reset').onclick=()=>send('clearLists')
window.isle.listen(s=>{
 $('#tools').hidden=!s.active;$('#nav').hidden=s.active;$('main').hidden=s.active
 if(s.active){
  $('#domain').textContent=s.problem||new URL(s.current).origin
  $('#stats').textContent=Object.values(s.counter).reduce((a,b)=>a+b,0)+' blocked'
  $('#stats').title=Object.entries(s.counter).map(([k,v])=>k+' · '+v).join(' / ')
  $('#toggle span').textContent=s.enabled?'Filtering on':'Network off'
  $('#toggle').classList.toggle('safe',s.enabled)
 }else{
  render(s.sites)
  $('#liststate').textContent=s.extended?'EasyList and EasyPrivacy are installed.':'Built-in rules are active. Add EasyList and EasyPrivacy for broader coverage.'
  $('#lists').textContent=s.extended?'Refresh lists':'Download lists'
  $('#reset').hidden=!s.extended
  if(s.problem)toast(s.problem)
 }
})
send('state')
