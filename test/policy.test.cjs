const test=require('node:test')
const assert=require('node:assert/strict')
const {decide,makeEngine,address,sameSite}=require('../app/policy.cjs')
const engine=makeEngine(),first='https://media.example.org'
test('HTTPS only',()=>{
 for(const text of ['javascript:alert(1)','file:///etc/passwd','http://evil.com','https://x@y.com','https://user:password@example.com','data:text/html,test'])assert.throws(()=>address(text))
 assert.equal(address('example.org').href,'https://example.org/')
})
test('site boundary includes private suffixes',()=>{
 assert(sameSite(first,'https://www.example.org'))
 for(const u of ['https://example.org.invalid','https://different.com','https://example.org.unrelated.net'])assert(!sameSite(first,u))
 assert(!sameSite('https://one.github.io','https://two.github.io'))
})
test('ad requests and content are differentiated',()=>{
 const decision=(url,resourceType='script')=>decide(first,{url,resourceType},engine)
 for(const u of ['https://ad.doubleclick.net/x','https://www.youtube.com/pagead/adview','https://youtube.com/api/stats/ads','https://imasdk.googleapis.com/js/sdk.js','https://media.example.org/vast.xml'])assert.equal(decision(u),'request',u)
 for(const u of ['https://www.youtube.com/youtubei/v1/player','https://cdn.example.org/play.mp4','https://example.org/video.m3u8','https://i.ytimg.com/thumb.jpg'])assert.equal(decision(u),'',u)
 assert.equal(decision('https://other.unrelated.com','mainFrame'),'redirect')
})
test('bulk import preserves heading groups, paths and the selected address',()=>{
 const {parse,merge}=require('../app/import.cjs')
 const rows=parse('Site A\\\nhttps\\://first.example.org/\\\nhttps\\://backup.example.org/home\\\n\\\nSite B (HD)\nwww.example.net/all-movies')
 assert.deepEqual(rows.map(r=>r.name),['Site A','Site B (HD)'])
 assert.equal(rows[0].urls[1],'https://backup.example.org/home')
 assert.equal(rows[1].urls[0],'https://www.example.net/all-movies')
 const sites=['first.example.org','backup.example.org'].map(host=>({name:host,url:'https://'+host,selected:'https://'+host,urls:['https://'+host]}))
 const profile=p=>({...p,selected:p.urls[0],url:address(p.url).origin})
 assert.equal(merge(rows,sites,profile),2)
 assert.equal(sites.length,2)
 sites[0].selected=rows[0].urls[1]
 assert.equal(merge(rows,sites,profile),0)
 assert.equal(sites[0].selected,'https://backup.example.org/home')
 assert.equal(parse('example.org,example.net example.com').length,3)
})
test('site names survive arbitrary domain changes without trusting URL decorations',()=>{
 for(const [from,to] of [['cineb.net','cineb.com'],['cineb.net','watchcineb99.co.uk'],['ww7-fmovies.com','ww5-fmovies.com'],['ww5-fmovies.com','new-fmovies123.site'],['vidbox.cx','vidboxstream.net'],['9anime.or.at','9-anime.tv'],['x.com','x.net']]){
   assert.equal(decide('https://'+from,{url:'https://'+to+'/watch',resourceType:'mainFrame'},engine),'',to)
 }
 for(const target of ['cineb.unrelated.net','unrelated.net/cineb','unrelated.net/?site=cineb','cineb.com@unrelated.net'])
   assert(!sameSite('cineb.net',target))
 assert(!sameSite('x.com','example.net'))
})
test('mirror routes and floating player advertisements',()=>{
 for(const [from,to] of [['cineb.st','cineb.eu'],['netmirror.live','netmirror.movie'],['ww5-fmovies.com','ww7-fmovies.com'],['9anime.me.ke','9anime.lu']]){
   assert(sameSite(from,to))
   assert(!sameSite(from,to+'.example.org'))
   assert(!sameSite(from,'https://'+to+'@example.net'))
   assert(!sameSite(from,'http://'+to))
   assert(!sameSite(from,'unrelated.example.org'))
 }
 assert(!sameSite('9anime.me.ke','9anime.lu.example.com'))
 assert(!sameSite('example.org','9anime.lu'))
 for(const host of ['qn.zamiaboort.com','pr.snarescarate.com','jh.foxcalqued.cyou'])
   assert.equal(decide(first,{url:'https://'+host+'/loader.js',resourceType:'script'},engine),'request')
 assert.equal(decide(first,{url:'https://www.google.com/recaptcha/api.js',resourceType:'script'},engine),'')
})
