const {contextBridge,ipcRenderer}=require('electron')
contextBridge.exposeInMainWorld('isle',{
  send:(action,payload)=>ipcRenderer.invoke('control',action,payload),
  menu:fn=>ipcRenderer.on('menu',()=>fn()),
  listen:fn=>ipcRenderer.on('state',(_,state)=>fn(state))
})
