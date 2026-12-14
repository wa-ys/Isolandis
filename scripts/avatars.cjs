const sharp=require('sharp')
const fs=require('node:fs')
const tiles=[
 ['ff626a','cc1249','<rect x="18" y="30" width="84" height="60" rx="18" fill="white"/><path d="M51 45L78 60 51 75Z" fill="#e82e47"/>'],
 ['3dcbc4','2879b3','<circle cx="86" cy="35" r="16" fill="#ffd188"/><path fill="#d4faf3" d="M0 89L40 33 77 88 93 64 120 93V120H0Z"/><path fill="#125571" d="M0 89L33 53 39 61 44 55 85 102 103 75 120 91V120H0Z"/><path fill="#08304e" d="M0 99Q34 78 68 99T120 98V120H0Z"/>'],
 ['8568f9','30205b','<g fill="#fff7de"><path d="M21 34L60 15 99 34V41H21ZM20 84H100V91H20ZM15 95H105V101H15Z"/><path stroke="#fff7de" stroke-width="9" d="M30 46V79M50 46V79M70 46V79M90 46V79"/></g>'],
 ['ffca65','ef8245','<path fill="#372541" d="M14 74L17 22 43 40Q60 35 77 40L103 22 106 74Q106 107 60 107T14 74"/><g fill="#ffdf81"><ellipse cx="39" cy="68" rx="12" ry="10"/><ellipse cx="81" cy="68" rx="12" ry="10"/></g><path d="M39 62V74M81 62V74" stroke="#372541" stroke-width="5"/><path d="M53 81H67L60 88Z" fill="#ff9595"/>'],
 ['2655a6','152346','<circle cx="60" cy="60" r="35" fill="#fb9876"/><path d="M25 51Q60 71 93 48M34 38Q52 47 83 35" fill="none" stroke="#ffd89b" stroke-width="7"/><path d="M25 58Q-15 97 60 72T95 39" fill="none" stroke="#b8faff" stroke-width="7"/><path d="M14 24h13m-6-6v13m70 59h15m-8-7v14" stroke="white" stroke-width="3"/>'],
 ['31d99e','13655f','<rect x="17" y="33" width="86" height="65" rx="21" fill="#cef7e6"/><rect x="25" y="43" width="70" height="43" rx="15" fill="#162d47"/><path stroke="#58ffd5" stroke-width="7" stroke-linecap="round" d="M43 60v9m34-9v9M53 73q7 6 14 0"/><path stroke="#cef7e6" stroke-width="5" d="M60 18v20"/><circle fill="#fff790" cx="60" cy="17" r="7"/>']
]
for(const dir of ['assets/avatars','android/app/src/main/res/drawable-nodpi']){
 fs.mkdirSync(dir,{recursive:true})
 tiles.forEach(([a,b,art],i)=>sharp(Buffer.from('<svg xmlns="http://www.w3.org/2000/svg" width="288" height="288" viewBox="0 0 120 120"><defs><linearGradient id="g" x2="0.3" y2="1"><stop stop-color="#'+a+'"/><stop offset="1" stop-color="#'+b+'"/></linearGradient><clipPath id="c"><rect width="120" height="120" rx="23"/></clipPath></defs><g clip-path="url(#c)"><rect width="120" height="120" fill="url(#g)"/>'+art+'</g></svg>')).png().toFile(dir+'/avatar'+i+'.png'))
}
