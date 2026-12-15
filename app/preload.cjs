const {contextBridge,ipcRenderer}=require('electron')
contextBridge.exposeInMainWorld('isle',{
  send:(action,payload)=>ipcRenderer.invoke('control',action,payload),
  progress:fn=>ipcRenderer.on('transfer',(_,pct)=>fn(pct)),
  menu:fn=>ipcRenderer.on('menu',(_,action)=>fn(action)),
  listen:fn=>ipcRenderer.on('state',(_,state)=>fn(state))
})
