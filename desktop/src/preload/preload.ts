// Preload : expose au rendu, via contextBridge, uniquement l'API Takeout à liste fermée.
import { contextBridge, ipcRenderer } from "electron";
import { exposeApi, ALLOWED } from "./bridge.js";

contextBridge.exposeInMainWorld("takeout", exposeApi(ipcRenderer, ALLOWED));
