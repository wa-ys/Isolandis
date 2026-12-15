const $=s=>document.querySelector(s), all=s=>document.querySelectorAll(s)
const send=window.isle.send
const drawer=$('#drawer')
let browsing=false
$('#hamburger').onclick=()=>{browsing=false;$('#open button').textContent='Open site';drawer.showModal()}
$('#browser').onclick=()=>{browsing=!browsing;$('#open button').textContent=browsing?'Start browser':'Open site';$('#url').focus()}
$('#addressBar').onsubmit=e=>{e.preventDefault();send('go',$('#location').value);$('#location').blur()}
$('#bulk').onclick=()=>{drawer.close();$('#importer').showModal()}
$('#exitBulk').onclick=()=>$('#importer').close()
$('#txt').onchange=async e=>{
 const file=e.target.files[0]
 if(!file)return
 if(file.size>1048576)return $('#importStatus').textContent='Choose a file under 1 MB.'
 $('#links').value=await file.text()
}
$('#importSites').onclick=async()=>{
 const n=await send('bulk',$('#links').value)
 if(!n)return $('#importStatus').textContent='No new valid sites. Check the list and remove duplicates.'
 $('#importer').close();$('#links').value=$('#txt').value=$('#importStatus').textContent=''
 page('library');toast(n+' profiles added or updated')
}
$('#shut').onclick=()=>drawer.close()
drawer.onclick=e=>{if(e.target===drawer&&e.clientX>drawer.getBoundingClientRect().right)drawer.close()}
$('#newProfile').onclick=()=>{drawer.close();edit()}
$('#done').onclick=()=>{managing=false;render(profiles)}
let timer
function toast(text){$('#toast').textContent=text;$('#toast').hidden=false;clearTimeout(timer);timer=setTimeout(()=>$('#toast').hidden=true,5000)}
function page(name){
  drawer.close()
  all('section').forEach(s=>s.hidden=s.id!==name)
  all('nav button').forEach(b=>b.classList.toggle('on',b.dataset.page===name))
  if(name==='demo') preview(false)
}
all('[data-page]').forEach(el=>el.onclick=()=>page(el.dataset.page))
$('#open').onsubmit=async e=>{
  e.preventDefault()
  const raw=$('#url').value
  if($('#remember').checked)await send('save',raw)
  if(!await send(browsing?'browse':'open',raw))return toast('Enter a valid HTTPS website address.')
  drawer.close();$('#url').value='';$('#remember').checked=false
}
let managing=false,profiles=[],previous
function picture(p){
 const tile=document.createElement('strong')
 tile.textContent=p.name.slice(0,1).toUpperCase()
 send('icon',p.url).then(src=>{
   if(!src||!tile.isConnected)return
   const img=document.createElement('img')
   img.alt='';img.onload=()=>tile.replaceChildren(img);img.src=src
 })
 return tile
}
function edit(p){
 previous=p?.id
 $('#save h2').textContent=p?'Edit profile':'Add profile'
 $('#remove').hidden=!p
 $('output').textContent=''
 $('#savedUrl').value=p?.selected||$('#url').value
 $('#nickname').value=p?.name||''
 $('#nickname').hidden=!p
 $('#save .primary').textContent=p?'Save changes':'Add profile'
 $('dialog').showModal()
}
$('#cancel').onclick=()=>$('dialog').close()
$('#remove').onclick=async()=>{await send('remove',previous);$('dialog').close()}
$('#save').onsubmit=async e=>{
 e.preventDefault()
 if(await send('save',{previous,url:$('#savedUrl').value,name:$('#nickname').value}))$('dialog').close()
 else $('output').textContent='Check that the address is valid and not already in use.'
}
$('#manage').onclick=()=>{page('library');managing=!managing;render(profiles)}
function render(sites){
 profiles=sites
 if(!sites.length)managing=false
 $('#manage').hidden=!sites.length
 $('#done').hidden=!managing
 $('#who').textContent=managing?'Manage profiles':'Who’s watching?'
 $('#manage').textContent=managing?'Done':'Manage profiles'
 $('#cards').replaceChildren()
 $('#count').textContent=sites.length
 $('#empty').hidden=sites.length>0
 sites.forEach(p=>{
  const b=document.createElement('button'),name=document.createElement('span')
  name.textContent=(managing?'Edit · ':'')+p.name
  b.title=p.url
  b.append(picture(p),name)
  b.onclick=()=>managing?edit(p):send('open',{id:p.id})
  $('#cards').append(b)
 })
 const add=document.createElement('button')
 add.id='add';add.innerHTML='<strong>＋</strong><span>Add profile</span>';add.onclick=()=>edit()
 $('#cards').append(add)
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
  $('#domain').textContent=s.problem||''
  $('#addressBar').hidden=!s.browser
  if(s.browser&&document.activeElement!==$('#location'))$('#location').value=s.current
  $('#stats').textContent=Object.values(s.counter).reduce((a,b)=>a+b,0)+' blocked'
  $('#stats').title=Object.entries(s.counter).map(([k,v])=>k+' · '+v).join(' / ')
  $('#toggle span').textContent=s.enabled?'Ad block on':'Ad block off'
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
