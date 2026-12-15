const {getDomain}=require('tldts')
let Request
const rules=[
  'doubleclick.net','googlesyndication.com','googleadservices.com','imasdk.googleapis.com',
  'zamiaboort.com','snarescarate.com','foxcalqued.cyou','dtscout.com','dtscdn.com','mrktmtrcs.net',
  'adnxs.com','adservice.google.com','popads.net','popcash.net','adsterra.com',
  'exoclick.com','taboola.com','outbrain.com','scorecardresearch.com','google-analytics.com',
  'ads-twitter.com','ads-api.twitter.com','ads-api.x.com','ads.facebook.com','an.facebook.com','ad.doubleclick.net',
  'adservice.google.ae','adroll.com','adsafeprotected.com','teads.tv','popunder.net','propellerads.com','mgid.com','adnxs-simple.com','adcolony.com','pubmatic.com','rubiconproject.com','openx.net','moatads.com','smartadserver.com',
  'adform.net','criteo.com','adsrvr.org','amazon-adsystem.com','ads.pubmatic.com'
].map(host=>'||'+host+'^').concat([
  '||youtube.com/api/stats/ads','||youtube.com/pagead/','||youtube.com/ptracking',
  '||youtube.com/get_midroll_info','||youtube.com/youtubei/v1/player/ad_break',
  '||youtube.com/youtubei/v1/feedback/ads','||google.com/pagead/',
  '*/preroll.xml^','*/vast.xml^','*/vmap.xml^','*/adserver/','*/ads/banner/',
]).join('\n')
function address(raw){
  if(typeof raw!=='string'||!raw.trim()||raw.length>4096||/[\\\s]/.test(raw.trim()))throw Error('Enter a valid HTTPS address.')
  const v=raw.trim()
  const u=new URL(/^[a-z][\w+.-]*:/i.test(v)?v:'https://'+v)
  if(u.protocol!=='https:'||u.username||u.password||!u.hostname.includes('.'))throw Error('Use HTTPS without embedded passwords.')
  return u
}
const siteKey=u=>getDomain(u.hostname,{allowPrivateDomains:true})||u.hostname
// Match the registrable name only. Hosts, paths and query parameters can contain decoys.
function siteName(domain){
  const label=domain.split('.')[0]
  if(label.startsWith('xn--')||/^[0-9]+$/.test(label))return ''
  return label.replace(/^w{2,3}[0-9]+-?/,'').replace(/-/g,'')
}
function sameSite(first,next){
  try{
    const from=siteKey(address(first)),to=siteKey(address(next))
    if(!from||!to)return false
    if(from===to)return true
    const name=siteName(from),target=siteName(to)
    return !!name&&(target===name||(name.length>=4&&target.includes(name)))
  }catch{return false}
}
function makeEngine(extra=''){
 const blocker=require('@ghostery/adblocker')
 Request=blocker.Request
 return blocker.FiltersEngine.parse(rules+'\n'+extra,{loadCosmeticFilters:false,loadExtendedSelectors:false})}
function decide(first,req,engine){
  const {url,resourceType:type}=req
  if(type==='mainFrame')return sameSite(first,url)?'':'redirect'
  if(/^(data|blob):/i.test(url))return ''
  if(!/^(https|wss):/i.test(url))return 'request'
  return engine.match(Request.fromRawDetails({url,type,sourceUrl:first})).match?'request':''
}
module.exports={address,makeEngine,sameSite,decide}
