const {contextBridge,ipcRenderer}=require('electron')
contextBridge.exposeInMainWorld('isle',{
  send:(action,payload)=>ipcRenderer.invoke('control',action,payload),
  listen:fn=>ipcRenderer.on('state',(_,state)=>fn(state))
})
