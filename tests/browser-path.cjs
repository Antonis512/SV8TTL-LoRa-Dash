// Picks the Chrome binary for Playwright browser tests.
// CHROME_PATH wins; otherwise the usual Windows Chrome install; otherwise Playwright's own Chromium.
const fs=require('node:fs');
const WINDOWS_CHROME='C:/Program Files/Google/Chrome/Application/chrome.exe';
function chromePath(){
  if(process.env.CHROME_PATH)return process.env.CHROME_PATH;
  if(process.platform==='win32'&&fs.existsSync(WINDOWS_CHROME))return WINDOWS_CHROME;
  return undefined;
}
module.exports={chromePath};
