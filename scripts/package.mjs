import {engines} from './engines.mjs'
import {packager} from '@electron/packager'
import {execFileSync} from 'node:child_process'
import fs from 'node:fs'
import path from 'node:path'
import sharp from 'sharp'
import pngToIco from 'png-to-ico'
const platform=process.platform
const arch=process.env.TARGET_ARCH||process.arch
if(!['x64','arm64'].includes(arch)) throw Error('Unsupported architecture')
const run=(cmd,args,cwd)=>execFileSync(cmd,args,{cwd,stdio:'inherit'})
const icon=path.resolve('assets/icon')
if(platform==='win32')fs.writeFileSync(icon+'.ico',await pngToIco(icon+'.png'))
if(platform==='darwin'){
 const set=path.resolve('.stage/AppIcon.iconset')
 fs.mkdirSync(set,{recursive:true})
 for(const size of [16,32,128,256,512])for(const scale of [1,2]){
   await sharp(icon+'.png').resize(size*scale).toFile(path.join(set,'icon_'+size+'x'+size+(scale===2?'@2x':'')+'.png'))
 }
 run('iconutil',['-c','icns',set,'-o',icon+'.icns'])
}
const [dir]=await packager({
 dir:'.',name:'Isolandis',appBundleId:'io.github.wa-ys.isolandis',out:'dist',
 extraResource:engines,platform,arch,asar:true,overwrite:true,prune:true,
 icon:platform==='linux'?undefined:icon,
 ignore:[/^\/node_modules\/hls\.js\/(?:src(?:\/|$)|dist\/(?!hls\.light\.min\.js$))/,/^\/(?:android|docs|test|scripts|dist|\.stage|\.github|\.git)(?:\/|$)/,/^\/assets\/icon\.(?:ico|icns)$/],
 darwinDarkModeSupport:true,osxSign:false
})
const prefix='Isolandis-'+({win32:'Windows',darwin:'macOS',linux:'Linux'})[platform]+'-'+arch
const dest=path.resolve('dist')
if(platform==='darwin'){
 run('codesign',['--force','--deep','--sign','-',path.join(dir,'Isolandis.app')])
 run('ditto',['-c','-k','--sequesterRsrc','--keepParent','Isolandis.app',path.join(dest,prefix+'.zip')],dir)
}else if(platform==='win32'){
 run('tar.exe',['-a','-cf',prefix+'.zip',path.basename(dir)],dest)
}else{
 run('tar',['-czf',prefix+'.tar.gz',path.basename(dir)],dest)
}

