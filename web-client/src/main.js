import * as THREE from 'three';
import './style.css';

const API = 'https://hm-virtual-world.malikhemanta297.workers.dev';
const $ = (id) => document.getElementById(id);
let session = null, socket = null, scene, camera, renderer, player, clock;
let keys = {}, lastSync = 0, online = 0;
const others = new Map();
let yaw = 0, pitch = -0.25, dragging = false, lastX = 0, lastY = 0;

function status(message) { $('status').textContent = message; }
async function request(path, body, token) {
  const response = await fetch(API + path, {
    method: body ? 'POST' : 'GET',
    headers: {'Content-Type':'application/json', ...(token ? {Authorization:`Bearer ${token}`} : {})},
    ...(body ? {body:JSON.stringify(body)} : {})
  });
  const data = await response.json();
  if (!response.ok) throw new Error(data.error || 'Server request failed');
  return data;
}

async function enter(path, body) {
  try {
    status('Connecting...');
    const data = await request(path, body);
    session = data;
    sessionStorage.setItem('hm-session', JSON.stringify(data));
    startGame();
  } catch (e) { status(e.message); }
}

$('guest-btn').onclick = () => {
  const displayName = $('player-name').value.trim();
  if (!displayName) return status('Enter your player name first.');
  enter('/api/guest/enter', {displayName, deviceLabel:'Web Browser'});
};
$('login-btn').onclick = () => {
  const email = $('email').value.trim(), password = $('password').value;
  if (!email || !password) return status('Enter email and password.');
  enter('/api/auth/login', {email,password,deviceLabel:'Web Browser'});
};
$('logout-btn').onclick = async () => {
  try { if(session?.accessToken) await request('/api/auth/logout',{},session.accessToken); } catch {}
  sessionStorage.removeItem('hm-session');
  location.reload();
};

function makeCharacter(color=0x19d6c1) {
  const group = new THREE.Group();
  const body = new THREE.Mesh(new THREE.CapsuleGeometry(.38,.75,5,10),new THREE.MeshStandardMaterial({color,roughness:.7}));
  body.position.y=.85; group.add(body);
  const head = new THREE.Mesh(new THREE.SphereGeometry(.27,16,12),new THREE.MeshStandardMaterial({color:0xe9b995}));
  head.position.y=1.55; group.add(head);
  const legs = new THREE.Mesh(new THREE.BoxGeometry(.48,.55,.3),new THREE.MeshStandardMaterial({color:0x203d68}));
  legs.position.y=.28; group.add(legs);
  return group;
}

function building(x,z,w,d,h,color) {
  const mesh = new THREE.Mesh(new THREE.BoxGeometry(w,h,d),new THREE.MeshStandardMaterial({color,roughness:.8}));
  mesh.position.set(x,h/2,z); scene.add(mesh);
  const roof = new THREE.Mesh(new THREE.BoxGeometry(w+.08,.12,d+.08),new THREE.MeshStandardMaterial({color:0x18364b}));
  roof.position.set(x,h+.05,z); scene.add(roof);
  for(let y=1.2;y<h-.5;y+=1.15) for(let sx=-w/2+.45;sx<w/2-.2;sx+=.85){
    const win=new THREE.Mesh(new THREE.BoxGeometry(.35,.42,.035),new THREE.MeshStandardMaterial({color:0x75d9e9,emissive:0x17445a}));
    win.position.set(x+sx,y,z-d/2-.02);scene.add(win);
  }
}

function createWorld() {
  scene = new THREE.Scene(); scene.background = new THREE.Color(0x8cc5dc); scene.fog=new THREE.Fog(0x8cc5dc,45,150);
  camera = new THREE.PerspectiveCamera(65,innerWidth/innerHeight,.1,300);
  renderer = new THREE.WebGLRenderer({antialias:true});
  renderer.setPixelRatio(Math.min(devicePixelRatio,1.7)); renderer.setSize(innerWidth,innerHeight-52);
  renderer.shadowMap.enabled=true; $('scene').appendChild(renderer.domElement);
  scene.add(new THREE.HemisphereLight(0xffffff,0x52677a,2));
  const sun=new THREE.DirectionalLight(0xffffff,2.2);sun.position.set(-25,40,20);scene.add(sun);
  const ground=new THREE.Mesh(new THREE.PlaneGeometry(220,220),new THREE.MeshStandardMaterial({color:0x579b70}));
  ground.rotation.x=-Math.PI/2;scene.add(ground);
  const roadmat=new THREE.MeshStandardMaterial({color:0x303c49});
  for(let z=-70;z<=70;z+=35){const road=new THREE.Mesh(new THREE.PlaneGeometry(220,9),roadmat);road.rotation.x=-Math.PI/2;road.position.set(0,.015,z);scene.add(road);}
  for(let x=-70;x<=70;x+=35){const road=new THREE.Mesh(new THREE.PlaneGeometry(9,220),roadmat);road.rotation.x=-Math.PI/2;road.position.set(x,.02,0);scene.add(road);}
  const colors=[0xd5b48a,0xb6c9d3,0xd18d73,0x91b7a6,0xc3b7d9];
  for(let x=-55;x<=55;x+=17) for(let z=-55;z<=55;z+=17){
    if(Math.abs(x)%35<10||Math.abs(z)%35<10) continue;
    building(x,z,7,7,5+Math.random()*17,colors[Math.floor(Math.random()*colors.length)]);
  }
  player=makeCharacter();scene.add(player);player.position.set(0,0,0);
  clock=new THREE.Clock();
  window.addEventListener('resize',resize);
  renderer.domElement.addEventListener('pointerdown',e=>{dragging=true;lastX=e.clientX;lastY=e.clientY;});
  window.addEventListener('pointerup',()=>dragging=false);
  window.addEventListener('pointermove',e=>{if(!dragging)return;yaw-=(e.clientX-lastX)*.005;pitch=Math.max(-.8,Math.min(.25,pitch+(e.clientY-lastY)*.003));lastX=e.clientX;lastY=e.clientY;});
  animate();
}
function resize(){if(!renderer)return;camera.aspect=innerWidth/(innerHeight-52);camera.updateProjectionMatrix();renderer.setSize(innerWidth,innerHeight-52);}
function animate(){
  requestAnimationFrame(animate);if(!renderer)return;
  const dt=Math.min(clock.getDelta(),.05);
  const forward=(keys.w||keys.ArrowUp?1:0)-(keys.s||keys.ArrowDown?1:0);
  const side=(keys.d||keys.ArrowRight?1:0)-(keys.a||keys.ArrowLeft?1:0);
  const moving=forward!==0||side!==0;
  const direction=new THREE.Vector3(side,0,-forward).normalize().applyAxisAngle(new THREE.Vector3(0,1,0),yaw);
  if(moving){player.position.addScaledVector(direction,dt*7);player.rotation.y=Math.atan2(direction.x,direction.z);}
  const target=new THREE.Vector3(player.position.x+Math.sin(yaw)*9,player.position.y+5+pitch*5,player.position.z+Math.cos(yaw)*9);
  camera.position.lerp(target,Math.min(1,dt*5));
  camera.lookAt(player.position.x,player.position.y+1,player.position.z);
  const now=performance.now();
  if(socket?.readyState===1 && now-lastSync>100){
    lastSync=now;socket.send(JSON.stringify({type:'player_state',x:player.position.x,y:0,z:player.position.z,rotY:player.rotation.y,speed:moving?7:0,anim:moving?'WALK':'IDLE'}));
  }
  for(const [id,obj] of others){obj.group.position.lerp(new THREE.Vector3(obj.data.x||0,0,obj.data.z||0),.25);obj.group.rotation.y=obj.data.rotY||0;}
  renderer.render(scene,camera);
}
function connectWorld(){
  const room=session.assignedRoom;
  const district=room?.districtId||'RESIDENTIAL';
  const wsUrl=API.replace('https://','wss://')+'/ws/district/'+encodeURIComponent(district)+'?token='+encodeURIComponent(session.accessToken);
  socket=new WebSocket(wsUrl);
  socket.onopen=()=>addChat('Connected to '+district);
  socket.onmessage=e=>{
    let msg;try{msg=JSON.parse(e.data)}catch{return}
    if(msg.type==='room_snapshot'){online=(msg.players||[]).length+1;for(const p of msg.players||[])addOther(p);}
    if(msg.type==='player_join'){addOther(msg.player);online++;}
    if(msg.type==='player_update'&&msg.player){const o=others.get(msg.player.playerId);if(o)o.data=msg.player;else addOther(msg.player);}
    if(msg.type==='player_leave'){removeOther(msg.playerId);online=Math.max(1,online-1);}
    if(msg.type==='chat_msg')addChat((msg.senderName||'Player')+': '+msg.text);
    if(msg.type==='error')addChat('Server: '+msg.message);
    $('online-label').textContent='Online: '+online;
  };
  socket.onclose=()=>addChat('Disconnected from city server.');
  socket.onerror=()=>addChat('Connection error.');
}
function addOther(p){
  if(!p?.playerId||p.playerId===session.playerId)return;
  if(others.has(p.playerId))return;
  const group=makeCharacter(0xf0b34e);scene.add(group);
  others.set(p.playerId,{group,data:p});
}
function removeOther(id){const o=others.get(id);if(o){scene.remove(o.group);others.delete(id);}}
function addChat(line){const log=$('chat-log');log.textContent=(log.textContent+'\n'+line).slice(-1800);log.scrollTop=log.scrollHeight;}
$('chat-form').onsubmit=e=>{
  e.preventDefault();const text=$('chat-input').value.trim();
  if(!text||socket?.readyState!==1)return;
  socket.send(JSON.stringify({type:'chat',text,channel:'GLOBAL'}));
  $('chat-input').value='';
};
window.addEventListener('keydown',e=>{if(['ArrowUp','ArrowDown','ArrowLeft','ArrowRight',' '].includes(e.key))e.preventDefault();keys[e.key.toLowerCase()]=true;});
window.addEventListener('keyup',e=>keys[e.key.toLowerCase()]=false);
document.querySelectorAll('[data-key]').forEach(btn=>{
  const key=btn.dataset.key;
  btn.addEventListener('pointerdown',e=>{e.preventDefault();keys[key]=true;});
  ['pointerup','pointercancel','pointerleave'].forEach(ev=>btn.addEventListener(ev,()=>keys[key]=false));
});
function startGame(){
  $('login-screen').classList.add('hidden');$('game-screen').classList.remove('hidden');
  $('player-label').textContent=session.displayName||'Player';
  createWorld();connectWorld();
}
try{
  const saved=JSON.parse(sessionStorage.getItem('hm-session')||'null');
  if(saved?.accessToken){session=saved;request('/api/auth/me',null,saved.accessToken).then(startGame).catch(()=>sessionStorage.removeItem('hm-session'));}
}catch{}
request('/api/health').then(d=>status(d.ok?'HM World server online':'Server unavailable')).catch(()=>status('Server connection unavailable'));
