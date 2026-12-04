package com.nuvio.tv.core.server

import android.content.Context
import com.nuvio.tv.R
import com.nuvio.tv.core.util.withAppLocale

internal object MuteWordsWebPage {

    fun html(baseContext: Context): String {
        val context = baseContext.withAppLocale()
        val appName = context.getString(R.string.app_name).html()

        return """
<!DOCTYPE html>
<html ${WebPageDirection.htmlAttributes(baseContext)}>
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no">
<title>$appName - Words to mute</title>
<style>
  * { margin: 0; padding: 0; box-sizing: border-box; -webkit-tap-highlight-color: transparent; }
  body { font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; background: #000; color: #fff; min-height: 100vh; line-height: 1.5; }
  .page { max-width: 600px; margin: 0 auto; padding: 0 1.25rem 5rem; }
  .header { text-align: center; padding: 2.5rem 0 2rem; border-bottom: 1px solid rgba(255,255,255,0.06); margin-bottom: 2rem; }
  .header-logo { height: 36px; width: auto; margin-bottom: 0.5rem; filter: brightness(0) invert(1); opacity: 0.9; }
  .header p { font-size: 0.9rem; color: rgba(255,255,255,0.5); }
  .intro { color: rgba(255,255,255,0.55); font-size: 0.9rem; margin-bottom: 1rem; }
  .intro b { color: #fff; font-weight: 600; }
  textarea { width: 100%; min-height: 45vh; background: #111; color: #fff; border: 1px solid rgba(255,255,255,0.18); border-radius: 14px; padding: 0.9rem 1rem; font-family: inherit; font-size: 1rem; line-height: 1.6; resize: vertical; }
  textarea:focus { outline: none; border-color: rgba(255,255,255,0.5); }
  .btn { display: block; width: 100%; margin-top: 1rem; background: #fff; color: #000; border: none; border-radius: 100px; padding: 0.95rem; font-family: inherit; font-size: 1rem; font-weight: 600; cursor: pointer; }
  .btn:disabled { opacity: 0.5; }
  .status { min-height: 24px; margin-top: 1rem; text-align: center; font-size: 0.9rem; color: rgba(135,239,172,0.95); }
  .status.error { color: rgba(207,102,121,0.95); }
</style>
</head>
<body>
<div class="page">
  <div class="header">
    <img src="/logo.png" alt="$appName" class="header-logo">
    <p>Words to mute</p>
  </div>
  <div class="intro">
    Your own words and phrases, <b>one per line</b>. Upper or lower case doesn't matter.
    End a word with <b>*</b> to also mute longer forms of it, for example <b>curse*</b> also mutes cursed and curses.
    The built-in lists (blasphemy, swearing, slurs) are switched on and off on the TV.
  </div>
  <textarea id="words" placeholder="Loading..." autocapitalize="none" autocorrect="off" spellcheck="false"></textarea>
  <button class="btn" id="save" disabled>Save to TV</button>
  <div class="status" id="status"></div>
</div>
<script>
const box=document.getElementById('words');
const save=document.getElementById('save');
const statusBox=document.getElementById('status');
function show(text,failed){statusBox.textContent=text;statusBox.className=failed?'status error':'status'}
fetch('/api/words').then(r=>r.json()).then(data=>{
  box.value=(data.words||[]).join('\n');
  box.placeholder='e.g.\noh my gosh\ncurse*';
  save.disabled=false;
}).catch(()=>{show('Could not reach the TV. Check that your phone is on the same Wi-Fi.',true)});
save.addEventListener('click',async()=>{
  save.disabled=true;
  show('Saving...',false);
  try{
    const response=await fetch('/api/words',{method:'POST',headers:{'Content-Type':'text/plain; charset=utf-8'},body:box.value});
    if(response.ok){show('Saved. The TV is using your words now.',false)}else{show('Could not save. Please try again.',true)}
  }catch(e){show('Could not reach the TV. Check that your phone is on the same Wi-Fi.',true)}
  save.disabled=false;
});
</script>
${WebPageDirection.AUTO_DIRECTION_SCRIPT}
</body>
</html>
""".trimIndent()
    }

    private fun String.html(): String = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}
