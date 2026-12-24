// SPDX-License-Identifier: GPL-3.0-only
// Music TV – Copyright (C) 2026 Jonathan Jackson – torusapps.com
// Forks must keep the torusapps.com credit. See NOTICE.
package uk.jj.musictv.core

/** The page a phone gets from the TV: a remote for you, a jukebox for party guests. Works in any phone browser. */
object LinkPage {
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private const val STYLE = """
:root{--bg:#120914;--card:#1f1222;--hi:#2c1a31;--text:#fbeef6;--dim:#bfa3b8;--pink:#ff4f8b;--amber:#ffb84d}
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}html,body{margin:0;height:100%}
body{font:16px/1.4 system-ui,-apple-system,Segoe UI,Roboto,sans-serif;background:radial-gradient(900px 480px at 80% -10%,#5a1d46 0,var(--bg) 65%) fixed;color:var(--text);padding:0 0 88px}
.wrap{max-width:520px;margin:0 auto;padding:16px 16px 24px}
header{display:flex;align-items:center;gap:10px;margin-bottom:14px}.mark{display:flex;gap:3px;align-items:center;height:28px}.mark i{width:5px;border-radius:3px;background:linear-gradient(var(--pink),var(--amber))}
h1{font-size:19px;margin:0;font-weight:800;letter-spacing:-.3px}h1 b{background:linear-gradient(90deg,var(--pink),var(--amber));color:#240616;border-radius:6px;font-size:11px;padding:2px 6px;vertical-align:3px;margin-left:5px}
.sub{color:var(--dim);font-size:13px}.card{background:var(--card);border-radius:20px;padding:16px;margin-bottom:12px}
.now{display:flex;gap:14px;align-items:center}.now img{width:84px;height:84px;border-radius:14px;object-fit:cover;background:var(--hi)}.now .t{font-weight:700;font-size:17px;line-height:1.25}
.t,.a{overflow:hidden;text-overflow:ellipsis;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical}.a{-webkit-line-clamp:1;color:var(--dim);font-size:14px}
input[type=range]{width:100%;accent-color:var(--pink);margin:12px 0 0}
.row{display:flex;gap:10px;justify-content:center;margin-top:12px;align-items:center}
button,.btn{border:0;color:var(--text);background:var(--hi);border-radius:16px;font:700 15px system-ui,sans-serif;padding:13px 16px;min-height:48px;cursor:pointer;display:inline-flex;align-items:center;justify-content:center;gap:8px;text-decoration:none}
button:active{transform:scale(.95)}button:focus-visible,input:focus-visible{outline:3px solid var(--amber);outline-offset:2px}
.main{background:linear-gradient(135deg,var(--pink),var(--amber));color:#240616}.round{width:64px;height:64px;border-radius:50%;padding:0}.sq{width:52px;height:52px;border-radius:50%;padding:0}
svg{width:24px;height:24px;fill:currentColor}
.pad{display:grid;grid-template-columns:repeat(3,76px);grid-template-rows:repeat(3,76px);gap:8px;justify-content:center}.pad button{padding:0}.pad .ok{border-radius:50%}
.three{display:grid;grid-template-columns:1fr 1fr 1fr;gap:8px;margin-top:12px}
.find{display:flex;gap:8px}.find input,.box{flex:1;min-width:0;width:100%;background:#160b19;border:2px solid #ff4f8b55;color:var(--text);border-radius:14px;padding:12px 14px;font-size:16px}
.seg{display:flex;gap:8px;margin:10px 0 0}.seg button{flex:1;min-height:40px;padding:8px;font-size:14px}.seg .on{background:var(--text);color:#240616}
.li{display:flex;gap:12px;align-items:center;padding:9px 0;border-top:1px solid #ffffff12}.li:first-child{border-top:0}.li img{width:48px;height:48px;border-radius:9px;object-fit:cover;background:var(--hi);flex:none}.li .m{flex:1;min-width:0}.li .t{font-weight:600;line-height:1.25}
.li button{min-height:44px;padding:8px 12px;border-radius:13px;font-size:14px;flex:none}.votes.on{background:var(--pink);color:#240616}
nav{position:fixed;left:0;right:0;bottom:0;background:#1a0d1df5;border-top:1px solid #ffffff14;display:flex;justify-content:center;padding:6px 8px calc(6px + env(safe-area-inset-bottom))}nav button{flex:1;max-width:130px;background:none;flex-direction:column;gap:2px;font-size:12px;color:var(--dim);padding:6px;border-radius:12px;min-height:52px}nav .on{color:var(--pink)}
.hide{display:none!important}.toast{position:fixed;left:50%;bottom:92px;transform:translate(-50%,120px);background:var(--text);color:#240616;font-weight:600;padding:11px 18px;border-radius:14px;transition:transform .25s;max-width:88vw;width:max-content;z-index:9}.toast.on{transform:translate(-50%,0)}
.bad{border:2px solid #ff6b6b88}.tag{font-size:12px;color:var(--amber)}h2{font-size:16px;margin:0 0 10px}
@media(prefers-reduced-motion:reduce){*{transition:none!important}}
"""
    private const val MARK = """<div class="mark" aria-hidden="true"><i style="height:28px"></i><i style="height:22px"></i><i style="height:16px"></i><i style="height:10px"></i></div>"""
    private fun head(t: String) = """<!doctype html><html lang="en-GB"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover"><meta name="theme-color" content="#120914"><title>$t</title><style>$STYLE</style></head>"""
    private fun top(name: String) = """<header>$MARK<div><h1>Music<b>TV</b></h1><div class="sub">${esc(name)}</div></div></header>"""
    private fun plain(name: String, h: String, p: String) = head("Music TV") + """<body><div class="wrap">${top(name)}<div class="card"><h2>$h</h2><div class="sub">$p</div></div></div></body></html>"""

    fun locked(name: String) = plain(name, "Scan the code on the TV", "On the TV, open Music TV and choose Phone and party in the menu, then scan the code with this phone's camera. Each code works once.")
    fun closed(name: String) = plain(name, "This party has finished", "If there's a new code on the TV, scan that one.")
    fun off(name: String) = plain(name, "The phone remote is switched off", "Turn it on from Phone and party on the TV.")

    private const val I_PLAY = """<svg viewBox="0 0 24 24"><path d="M8 5v14l11-7z"/></svg>"""
    private const val I_PAUSE = """<svg viewBox="0 0 24 24"><path d="M6 5h4v14H6zm8 0h4v14h-4z"/></svg>"""
    private const val I_NEXT = """<svg viewBox="0 0 24 24"><path d="M6 18l8.5-6L6 6zM16 6v12h2V6z"/></svg>"""
    private const val I_PREV = """<svg viewBox="0 0 24 24"><path d="M6 6h2v12H6zm3.5 6l8.5 6V6z"/></svg>"""
    private fun chev(d: Int) = """<svg viewBox="0 0 24 24" style="transform:rotate(${d}deg)"><path d="M7.4 15.4 12 10.8l4.6 4.6L18 14l-6-6-6 6z"/></svg>"""

    fun page(name: String, host: Boolean): String {
        val remote = if (!host) "" else """
<section id="p-remote" class="hide"><div class="card"><div class="pad"><span></span><button aria-label="Up" onclick="k('up')">${chev(0)}</button><span></span><button aria-label="Left" onclick="k('left')">${chev(-90)}</button><button class="ok main" onclick="k('ok')">OK</button><button aria-label="Right" onclick="k('right')">${chev(90)}</button><span></span><button aria-label="Down" onclick="k('down')">${chev(180)}</button><span></span></div>
<div class="three"><button onclick="k('back')">Back</button><button onclick="k('home')">Home</button><button onclick="k('menu')">Options</button><button onclick="k('voldown')">Quieter</button><button onclick="k('mute')">Mute</button><button onclick="k('volup')">Louder</button></div>
<div class="row"><button style="flex:1" onclick="k('look')">Cover, lyrics, video, visualiser</button></div></div>
<div class="card"><h2>Type on the TV</h2><form class="find" onsubmit="txt();return false"><input id="tx" aria-label="Text for the TV" placeholder="Search or a name" autocomplete="off"><button class="main">Send</button></form></div></section>
<section id="p-more" class="hide"><div class="card"><h2>Party</h2><div class="sub" id="ps">Guests scan a code on the TV to add songs and vote.</div><div class="row"><button class="main" id="pb" style="flex:1" onclick="party()">Start a party</button><button id="pl" class="hide" style="flex:1" onclick="lock()">Close the queue</button></div></div>
<div class="card"><h2>Backup</h2><div class="sub">Songs, playlists and artists for every profile, saved as a file on this phone. The TV asks before it sends or adds anything.</div><div class="row"><button style="flex:1" onclick="backup()">Save to this phone</button><label class="btn" style="flex:1">Restore<input type="file" accept=".json,application/json" style="position:absolute;opacity:0;width:1px;height:1px" onchange="restore(this)"></label></div></div>
<div class="card"><div class="sub" id="who">Linked to this TV</div><div class="row"><button style="flex:1" onclick="forget()">Disconnect this phone</button></div></div>
<div class="sub">This page only talks to your TV over your own Wi-Fi. Use it on a network you trust.</div></section>"""
        val nav = if (host) """<button data-p="now" class="on" onclick="go('now')">Playing</button><button data-p="add" onclick="go('add')">Add music</button><button data-p="remote" onclick="go('remote')">Remote</button><button data-p="more" onclick="go('more')">More</button>"""
            else """<button data-p="now" class="on" onclick="go('now')">Playing</button><button data-p="add" onclick="go('add')">Add songs</button>"""
        val controls = if (host) """<input type="range" id="sk" min="0" max="1000" value="0" aria-label="Move through the song"><div class="row"><button class="sq" aria-label="Previous song" onclick="k('prev')">$I_PREV</button><button class="round main" id="pp" aria-label="Play or pause" onclick="k('playpause')">$I_PLAY</button><button class="sq" aria-label="Next song" onclick="k('next')">$I_NEXT</button></div>"""
            else """<div class="row"><input class="box" id="nm" maxlength="20" aria-label="Your name" placeholder="Your name" onchange="post('/g/name',{name:this.value})"></div>"""
        return head(if (host) "Music TV" else "Party on Music TV") + """<body><div class="wrap">${top(name)}
<div class="card bad hide" id="off"><h2 id="oh">Not connected</h2><div class="sub" id="ob"></div></div>
<section id="p-now"><div class="card"><div class="now"><img id="im" alt=""><div style="min-width:0"><div class="t" id="tt">Nothing playing</div><div class="a" id="ar"></div><div class="tag" id="by"></div></div></div>$controls</div>
<div class="card"><h2 id="qh">Up next</h2><div id="q"></div></div></section>
<section id="p-add" class="hide"><div class="card"><form class="find" onsubmit="find();return false"><input id="s" type="search" aria-label="Find a song" placeholder="Song or artist" enterkeyhint="search" autocomplete="off"><button class="main">Find</button></form><div class="seg" role="group" aria-label="What to find"><button id="k1" class="on" onclick="kind('songs')">Songs</button><button id="k2" onclick="kind('videos')">Videos</button></div></div><div class="card hide" id="rc"><div id="r"></div></div></section>$remote
</div><nav>$nav</nav><div class="toast" id="to" role="status"></div>
<script>
var H=$host,B=H?'/api':'/g',kd='songs',lastId='',drag=false,S={};
function $(i){return document.getElementById(i)}
function el(t,c,x){var e=document.createElement(t);if(c)e.className=c;if(x!=null)e.textContent=x;return e}
function toast(m){var t=$('to');t.textContent=m;t.classList.add('on');clearTimeout(t._h);t._h=setTimeout(function(){t.classList.remove('on')},2600)}
function off(h,b){$('off').classList.toggle('hide',!h);if(h){$('oh').textContent=h;$('ob').textContent=b||''}}
function req(u,o){o=o||{};o.credentials='same-origin';return fetch(u,o).then(function(r){return r.json().catch(function(){return{}}).then(function(j){if(r.status==401)off('Not connected',j.error);j.ok=r.ok;return j})}).catch(function(){return{ok:false,error:"Can't reach the TV. Is this phone on the same Wi-Fi?"}})}
function post(u,b,okMsg){return req(u,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(b||{})}).then(function(j){if(!j.ok)toast(j.error||"Didn't reach the TV");else if(okMsg)toast(okMsg);return j})}
function k(x){if(navigator.vibrate)navigator.vibrate(12);post('/api/key',{key:x}).then(function(){setTimeout(poll1,350)})}
function go(p){['now','add','remote','more'].forEach(function(x){var s=$('p-'+x);if(s)s.classList.toggle('hide',x!=p)});document.querySelectorAll('nav button').forEach(function(b){b.classList.toggle('on',b.dataset.p==p)});if(p=='add')$('s').focus()}
function kind(x){kd=x;$('k1').classList.toggle('on',x=='songs');$('k2').classList.toggle('on',x=='videos');if($('s').value.trim())find()}
function fmt(s){s=Math.floor(s);return Math.floor(s/60)+':'+String(s%60).padStart(2,'0')}
function line(o,acts){var d=el('div','li'),i=el('img');i.src='/art?id='+encodeURIComponent(o.id);i.alt='';i.loading='lazy';var m=el('div','m');m.append(el('div','t',o.title),el('div','a',o.artist+(o.dur&&!H?' · '+fmt(o.dur):'')));if(o.by)m.append(el('div','tag','Added by '+o.by));d.append(i,m);acts.forEach(function(a){var b=el('button',a.c||'',a.t);if(a.l)b.setAttribute('aria-label',a.l);b.onclick=function(){a.f(b)};d.append(b)});return d}
function find(){var q=$('s').value.trim();if(!q)return;$('s').blur();$('rc').classList.remove('hide');$('r').textContent='Looking…';req(B+'/search?kind='+kd+'&q='+encodeURIComponent(q)).then(function(j){var r=$('r');r.textContent='';if(!j.ok){r.textContent=j.error||'Try again';return}if(!j.songs.length){r.textContent='Nothing found. Try the artist and the song name.';return}
j.songs.forEach(function(s){r.append(line(s,H?[{t:'Play',c:'main',f:function(){post('/api/play',{id:s.id},'Playing on the TV')}},{t:'Add',f:function(b){post('/api/queue',{id:s.id},'Added to the queue').then(function(x){if(x.ok)b.textContent='Added'})}}]:[{t:'Add',c:'main',f:function(b){post('/g/add',{id:s.id},'Added to the queue').then(function(x){if(x.ok){b.textContent='Added';b.disabled=true}})}}]))})})}
function draw(s){S=s;off(s.blocked,'');$('tt').textContent=s.title||'Nothing playing';$('ar').textContent=s.artist||(s.title?'':(H?'Add a song or pick one on the TV':'Be the first to add a song'));$('by').textContent=s.by?'Added by '+s.by:'';
if((s.id||'')!=lastId){lastId=s.id||'';if(lastId){$('im').src='/art?id='+encodeURIComponent(lastId);$('im').style.visibility='visible'}else $('im').style.visibility='hidden'}
if(H){$('pp').innerHTML=s.playing?'$I_PAUSE':'$I_PLAY';if(!drag)$('sk').value=s.dur?1000*s.pos/s.dur:0;$('who').textContent='Linked to '+(s.profile||'this TV')+' on '+s.tv;$('pb').textContent=s.party?'End the party':'Start a party';$('pl').classList.toggle('hide',!s.party);$('pl').textContent=s.locked?'Open the queue':'Close the queue';$('ps').textContent=s.party?s.guests+(s.guests==1?' guest has joined.':' guests have joined.')+' The code is on the TV.':'Guests scan a code on the TV to add songs and vote.'}
else{if(document.activeElement!=$('nm')&&s.name)$('nm').value=s.name;$('qh').textContent=s.locked?'Up next (the host has closed the queue)':'Up next'}
var q=$('q'),l=s.queue||[],sig=JSON.stringify(l);if(q._s==sig)return;q._s=sig;q.textContent='';if(!l.length){q.append(el('div','sub',H?'Nothing waiting.':'Nothing waiting. Add something!'));return}
l.forEach(function(o){var a=[];if(o.guest||!H){if(o.guest)a.push({t:'▲ '+o.votes,c:'votes'+(o.mine?' on':''),l:o.votes+' votes for '+o.title,f:function(){if(!H)post('/g/vote',{uid:o.uid,on:String(!o.mine)}).then(poll1)}})}if(H){a.push({t:'Play',l:'Play '+o.title+' now',f:function(){post('/api/jump',{uid:o.uid}).then(poll1)}});a.push({t:'✕',l:'Remove '+o.title,f:function(){post('/api/remove',{uid:o.uid}).then(poll1)}})}q.append(line(o,a))})}
function poll1(){return req(B+'/state').then(function(j){if(j.ok)draw(j);else if(j.error&&$('off').classList.contains('hide'))off('Not connected',j.error)})}
function loop(){poll1().then(function(){setTimeout(loop,document.hidden?8000:2000)})}
if(H){$('sk').addEventListener('input',function(){drag=true});$('sk').addEventListener('change',function(){drag=false;if(S.dur)post('/api/seek',{ms:Math.round(this.value/1000*S.dur)})})}
function txt(){var v=$('tx').value.trim();if(v)post('/api/text',{text:v},'Sent to the TV')}
function party(){post('/api/party',{do:S.party?'stop':'start'},S.party?'Party over':'Party started. The code is on the TV.').then(poll1)}
function lock(){post('/api/party',{do:S.locked?'unlock':'lock'}).then(poll1)}
function backup(){toast('Say yes on the TV');fetch('/api/backup',{credentials:'same-origin'}).then(function(r){if(!r.ok)return r.json().then(function(j){toast(j.error)});var n=(r.headers.get('Content-Disposition')||'').match(/filename="(.+?)"/);return r.blob().then(function(b){var a=el('a');a.href=URL.createObjectURL(b);a.download=n?n[1]:'Music TV backup.json';a.click();toast('Saved to this phone')})}).catch(function(){toast("Can't reach the TV")})}
function restore(i){var f=i.files[0];i.value='';if(!f)return;toast('Say yes on the TV');f.text().then(function(t){return req('/api/restore',{method:'POST',headers:{'Content-Type':'application/json'},body:t})}).then(function(j){toast(j.message||j.error||'Restored')})}
function forget(){post('/api/forget').then(function(){off('Disconnected','Scan the code on the TV to link this phone again.')})}
loop();
</script></body></html>"""
    }
}
