'use strict';
const routes = [
  ['乐山站', '乐山大佛景区', '13.6 km', '28 分钟', '多云 23°C', '户外步行较多，建议穿舒适的鞋。', 'M193 122L260 100 284 121 346 101 365 60 450 50'],
  ['成都东站', '成都世纪城国际会展中心', '15.2 km', '36 分钟', '小雨 19°C', '路面湿滑，记得带伞并预留进场时间。', 'M193 122L223 68 282 49 324 84 393 76 450 50'],
  ['重庆北站', '解放碑', '10.8 km', '32 分钟', '晴 27°C', '日间较热，记得补水并提前确认会面地点。', 'M193 122L241 140 285 119 320 67 409 84 450 50']
];
const el = id => document.getElementById(id);
const choices = document.querySelectorAll('[data-id]');
let routeId = 0;
let state = 'ready';
function draw(next) {
  state = next;
  const [from,to,km,duration,weather,tip,path] = routes[routeId];
  const [name,email] = el('who').value.split(' · ');
  const time = el('time').value;
  const statuses = {ready:'等待生成', draft:'等待确认', cancelled:'已取消', sent:'已模拟发送'};
  choices.forEach(b => b.setAttribute('aria-pressed', String(Number(b.dataset.id) === routeId)));
  for (const [key,value] of Object.entries({from,to,km,duration,weather})) el(key).textContent = value;
  el('route').setAttribute('d', path);
  el('request').textContent = '请给' + name + '生成出行提醒，' + time + '从' + from + '出发，前往' + to + '。';
  el('status').textContent = statuses[state];
  el('status').classList.toggle('done', state === 'sent');
  el('actions').hidden = state !== 'draft';
  el('generate').textContent = state === 'ready' ? '生成出行邮件 →' : '重新生成邮件 →';
  const hasDraft = state === 'draft' || state === 'sent';
  el('subject').textContent = hasDraft ? '出行提醒｜' + from + ' → ' + to : state === 'ready' ? '准备好生成邮件了' : '本次草稿已取消';
  el('address').textContent = hasDraft ? '收件人　' + name + ' <' + email + '>' : '';
  el('message').textContent = hasDraft
    ? name + '，你好！\\n' + time + '从' + from + '前往' + to + '，驾车约 ' + km + '，预计用时 ' + duration + '。目的地天气为' + weather + '。' + tip
      + (state === 'sent' ? '\\n模拟流程完成，没有发送真实邮件。' : '')
    : (state === 'ready' ? '选择行程、收件人和时间，点击「生成出行邮件」查看包含路线和天气的提醒。' : '没有发送邮件。可以调整行程后重新生成。');
}
choices.forEach(b => b.onclick = () => {routeId = Number(b.dataset.id); draw('ready');});
el('who').onchange = el('time').onchange = () => draw('ready');
el('generate').onclick = () => {
  draw('draft');
  if (matchMedia('(max-width: 850px)').matches) el('subject').scrollIntoView({block:'center'});
};
el('cancel').onclick = () => {if (state === 'draft') draw('cancelled');};
el('confirm').onclick = () => {if (state === 'draft') draw('sent');};
el('reset').onclick = () => {
  routeId = 0;
  el('who').selectedIndex = el('time').selectedIndex = 0;
  draw('ready');
};
draw('ready');
