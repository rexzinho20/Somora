const { contextBridge, webUtils } = require('electron');
const { pathToFileURL } = require('url');
contextBridge.exposeInMainWorld('somora', {
  endereco: file => pathToFileURL(webUtils.getPathForFile(file)).href
});
