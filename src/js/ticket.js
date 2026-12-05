const projectId = ticketQuery.get('projectId');
const ticketNumber = ticketQuery.get('number');
const ticketEndpoint = ticketUrl(projectId, ticketNumber);
const projectEndpoint = '/api/v1/projects/' + encodeURIComponent(projectId || '');
const errorNode = document.querySelector('#ticket-error');
const attachButton = withIcon(document.querySelector('#attach-button'),'clip');
const fileInput = document.querySelector('#attach-files');
const attachmentError = document.querySelector('#attachment-error');

let user;
let ticket;
let project;
let members = [];
let versions = [];
let attachments = [];
let fixes = [];
let expectedResult;
let fixesError = null;

const member = id => members.find(item => item.id === id);
const manages = () => rolePermissions(user.role).lead;
const assigned = () => ticket.assigneeId === user.id;
const canDevelop = () => rolePermissions(user.role).develop &&
  (manages() || assigned() || (ticket.status === 'OPEN' && !ticket.assigneeId));
const canReview = () => rolePermissions(user.role).review && ticket.status === 'IN_REVIEW';
const canReassign = () => ['OPEN','IN_PROGRESS'].includes(ticket.status) && ticket.assigneeId &&
  (manages() || (user.role === 'DEVELOPER' && assigned()));
const nextAttempt = () => Math.max(0,...fixes.map(fix => fix.number)) + 1;
const pendingFix = () => fixes.find(fix => !fix.reviewResult);
const acceptedFix = () => [...fixes].reverse().find(fix => fix.reviewResult === 'ACCEPTED');
const ticketLabel = () => 'BT-' + ticket.number;

function renderHeading() {
  document.querySelector('#ticket-meta').replaceChildren(
    element('span','',ticketLabel()),statusBadge(ticket.status),priorityLabel(ticket.priority)
  );
  document.querySelector('#ticket-title').textContent = ticket.title || 'Черновик';
  const author = shortName(member(ticket.creatorId)?.name);
  document.querySelector('#ticket-subtitle').textContent = [
    author ? 'Создал ' + author : '',
    formatDate(ticket.createdAt),
    project.name,
    ticket.versionNumber ? 'версия ' + ticket.versionNumber : ''
  ].filter(Boolean).join(' · ');
  document.title = ticketLabel() + ' — ' + (ticket.title || 'Тикет') + ' — БагТрекер';
  const actions = document.querySelector('#ticket-actions');
  actions.replaceChildren();
  if (['DRAFT','OPEN'].includes(ticket.status) && (manages() || ticket.creatorId === user.id) ||
      ticket.status === 'IN_PROGRESS' && user.role === 'DEVELOPER' && assigned()) {
    const edit = withIcon(element('a','button','Редактировать'),'edit');
    edit.href = 'ticket-form.html' + ticketLink(projectId,ticketNumber);
    actions.append(edit);
  }
  if (canReassign()) {
    const reassign = actionButton('Переназначить','','swap');
    reassign.addEventListener('click',showReassign);
    actions.append(reassign);
  }
  if (ticket.status === 'OPEN' && canDevelop()) {
    const take = actionButton('Взять в работу','primary','play');
    take.addEventListener('click',() => changeTicket(take,'/status','POST',{status:'IN_PROGRESS'}));
    actions.append(take);
  }
}

function renderNotices() {
  const slot = document.querySelector('#ticket-notice');
  slot.replaceChildren();
  if (ticket.status === 'OPEN' && assigned() && user.role === 'DEVELOPER') {
    slot.append(notice('Вы назначены ответственным. Нажмите «Взять в работу», чтобы начать исправление, или переназначьте тикет с указанием причины.'));
  } else if (ticket.status === 'CLOSED') {
    const fix = acceptedFix();
    const reviewer = shortName(member(fix?.reviewerId)?.name);
    const version = fix?.versionNumber ? ' в версии ' + fix.versionNumber : '';
    const review = fix && reviewer ? ' Исправление проверил(а) ' + reviewer + ' ' + formatDate(fix.reviewedAt) + '.' : '';
    slot.append(notice('Баг исправлен' + version + ', тикет закрыт.' + review +
      ' Тикет и вложения сохранены в истории проекта.', 'success'));
  }
}

function renderDescription() {
  document.querySelector('#description').textContent = ticket.description || 'Описание не указано';
  const steps = document.querySelector('#steps');
  steps.replaceChildren();
  const lines = (ticket.stepsToReproduce || '').split(/\r?\n/).map(line => line.trim()).filter(Boolean);
  if (lines.length > 1 && lines.every(line => /^\d+[.)]\s*/.test(line))) {
    const list = element('ol');
    for (const line of lines) list.append(element('li','',line.replace(/^\d+[.)]\s*/,'')));
    steps.append(list);
  } else {
    steps.append(element('p','multiline',ticket.stepsToReproduce || '—'));
  }
  document.querySelector('#expected-result').textContent = expectedResult || '—';
}

function detailRow(dl,label,value) {
  const dt = element('dt','',label);
  const dd = element('dd');
  if (value instanceof Node) dd.append(value);
  else dd.textContent = value || '—';
  dl.append(dt,dd);
  return dd;
}

function renderDetails() {
  const details = document.querySelector('#details');
  const assignmentNotice = document.querySelector('#assignment-notice');
  details.replaceChildren();
  assignmentNotice.replaceChildren();
  detailRow(details,'Статус',statusBadge(ticket.status));
  detailRow(details,'Приоритет',priorityLabel(ticket.priority));
  const projectLink = element('a','',project.name);
  projectLink.href = 'project.html?id=' + encodeURIComponent(projectId);
  detailRow(details,'Проект',projectLink);
  detailRow(details,'Найден в версии',ticket.versionNumber);
  if (ticket.status === 'CLOSED' && acceptedFix()?.versionNumber) {
    detailRow(details,'Исправлен в версии',badge(acceptedFix().versionNumber,'accepted',false));
  }
  if (manages() && ticket.status === 'OPEN' && !ticket.assigneeId) {
    const label = element('dt','detail-full','Ответственный');
    const cell = element('dd','detail-full assignment-inline');
    let chosen = '';
    const picker = assigneePicker('Ответственный',value => { chosen = value; assign.disabled = !value; },false);
    const assign = actionButton('Назначить ответственного','primary','user');
    assign.disabled = true;
    picker.setMembers(members);
    assign.addEventListener('click',() => changeTicket(assign,'/assignment','PATCH',{assigneeId:chosen}));
    cell.append(picker.node,assign);
    details.append(label,cell);
    assignmentNotice.append(notice('Тестировщик не назначил ответственного при создании. Назначьте разработчика — тикет появится у него в «Назначенных мне».','warning'));
    if (ticketQuery.has('assign')) picker.focus();
  } else {
    const assignee = member(ticket.assigneeId);
    detailRow(details,'Ответственный',person(assignee && {...assignee,displayName:shortName(assignee.name)}));
  }
  const creator = member(ticket.creatorId);
  detailRow(details,'Автор',person(creator && {...creator,displayName:shortName(creator.name)},'sm','—'));
  const deadline = element('span',overdue(ticket) ? 'deadline-overdue' : '',formatDate(ticket.deadline));
  if (ticket.deadline) deadline.prepend(icon('clock'),document.createTextNode(' '));
  detailRow(details,'Дедлайн',deadline);
  if (ticket.planningReason) detailRow(details,'Основание',ticket.planningReason);
  if (ticket.reassignmentReason) detailRow(details,'Причина переназначения',ticket.reassignmentReason);
  detailRow(details,'Создан',formatDate(ticket.createdAt));
}

function renderAttachments() {
  const general = attachments.filter(file => !file.fixNumber);
  document.querySelector('#attachments-title').textContent = 'Вложения · ' + general.length;
  const list = document.querySelector('#attachments');
  list.replaceChildren();
  if (!general.length) {
    const state = emptyState('Вложений пока нет','clip');
    state.style.gridColumn = '1 / -1';
    list.append(state);
  } else {
    for (const file of general) list.append(fileCard(file,{endpoint:ticketEndpoint,members}));
  }
  attachButton.hidden = ticket.status === 'CLOSED';
}

function solutionLinks(links) {
  const block = element('div','solution-links');
  for (const attachment of links) {
    if (!safeLink(attachment.url)) continue;
    const data = linkInfo(attachment.url);
    const anchor = element('a','solution-link' + (data.icon === 'commit' ? ' commit-link' : ''));
    anchor.href = attachment.url;
    anchor.target = '_blank';
    anchor.rel = 'noopener noreferrer';
    anchor.append(icon(data.icon),element('span','',attachment.url.replace(/^https?:\/\//i,'')));
    block.append(anchor);
  }
  return block;
}

function fixReview(fix,files) {
  const review = element('div','review-box ' + fix.reviewResult.toLowerCase());
  const reviewer = member(fix.reviewerId);
  const header = element('div','review-heading');
  header.append(avatar(reviewer?.name,reviewer?.role,'sm'),
    element('span','', [shortName(reviewer?.name) || 'Проверяющий', 'проверено ' + formatDate(fix.reviewedAt)].join(' · ')));
  review.append(header);
  if (fix.reviewComment) review.append(element('p','multiline',fix.reviewComment));
  if (files.length) {
    const grid = element('div','file-grid');
    for (const file of files) grid.append(fileCard(file,{endpoint:ticketEndpoint,members}));
    review.append(grid);
  }
  return review;
}

function fixCard(fix, active = false) {
  const panel = element('article','panel fix-card');
  const heading = element('div','fix-head');
  const title = (active && !fix.reviewResult ? 'Исправление на проверке' : 'Исправление') + ' · попытка ' + fix.number;
  const result = fix.reviewResult || 'PENDING';
  const resultName = {PENDING:'Ожидает проверки',ACCEPTED:'Принято',REJECTED:'Отклонено'}[result];
  heading.append(element('h2','',title),badge(resultName,result));
  const meta = element('div','fix-meta');
  const developer = member(fix.developerId);
  const submission = fix.submittedAt
    ? 'передано на проверку ' + formatDate(fix.submittedAt)
    : 'дата передачи неизвестна';
  meta.append(avatar(developer?.name,developer?.role,'sm'),
    element('span','',[shortName(developer?.name),submission,fix.versionNumber ? 'версия ' + fix.versionNumber : ''].filter(Boolean).join(' · ')));
  panel.append(heading,meta);
  const body = element('div','fix-body');
  const description = element('div');
  description.append(element('p','fix-body-label','Описание изменений'),
    element('p','multiline',fix.description || (fix.legacySubmission ? 'Описание старой попытки не сохранилось.' : 'Описание не указано.')));
  body.append(description);
  const related = attachments.filter(file => file.fixNumber === fix.number);
  const links = related.filter(file => file.type === 'COMMIT_LINK');
  if (links.length) {
    const section = element('div');
    section.append(element('p','fix-body-label','Ссылки на решение'),solutionLinks(links));
    body.append(section);
  }
  if (fix.reviewResult) body.append(fixReview(fix,related.filter(file => file.type !== 'COMMIT_LINK')));
  panel.append(body);
  if (active && canReview()) panel.append(reviewActions(fix.number));
  return panel;
}

function reviewActions(number) {
  const footer = element('div','fix-footer');
  const reject = actionButton('Вернуть на доработку','danger','return');
  const accept = actionButton('Принять и закрыть','success','check');
  reject.addEventListener('click',() => showReview(false,number));
  accept.addEventListener('click',() => showReview(true,number));
  footer.append(reject,accept);
  return footer;
}

function workCard() {
  const pending = pendingFix();
  const attempt = pending && !pending.submittedAt ? pending.number : nextAttempt();
  const panel = element('section','panel fix-card');
  const heading = element('div','fix-head');
  heading.append(element('h2','','Исправление · попытка ' + attempt),badge('В работе','IN_PROGRESS'));
  panel.append(heading);
  const form = element('form','fix-form');
  form.innerHTML = `
    <label>Описание изменений <span class="subtle">(необязательно)</span>
      <textarea name="description" placeholder="Что изменено в коде и как проверить" rows="4"></textarea>
      <span class="field-hint">Что изменено в коде и как проверить</span>
    </label>
    <label class="narrow-select">Исправленная версия <span class="subtle">(необязательно)</span>
      <select name="versionNumber"><option value="">Не выбрана</option></select>
      <span class="field-hint">Только версии проекта в статусе «Планируется»</span>
    </label>
    <div><p class="field-label">Ссылки на решение <span class="subtle">(коммиты, MR)</span></p>
      <div class="file-grid" id="working-links"></div>
      <div class="fix-link-entry"><label class="field-icon"><input type="url" name="url" maxlength="2000" placeholder="Вставьте ссылку на коммит или merge request" aria-label="Ссылка на решение"></label>
        <button type="button" id="add-fix-link">Добавить</button></div>
      <p class="error" id="link-error" role="alert"></p>
    </div>
    <p class="error" role="alert" id="fix-error"></p>
    <div class="fix-footer"><span class="subtle">После передачи тикет получит статус «На проверке»</span>
      <button type="submit" class="primary">Передать на проверку</button></div>`;
  form.querySelector('.field-icon').prepend(icon('link'));
  const fields = form.elements;
  for (const version of versions.filter(version => version.status === 'PLANNED')
    .sort((a,b) => b.number.localeCompare(a.number,'ru',{numeric:true}))) {
    fields.versionNumber.add(new Option(version.number + ' · планируется',version.number));
  }
  if (pending && !pending.submittedAt) {
    fields.description.value = pending.description || '';
    fields.versionNumber.value = pending.versionNumber || '';
  }
  const linked = new Set();
  if (pending && !pending.submittedAt) {
    for (const item of attachments.filter(file => file.fixNumber === pending.number && file.type === 'COMMIT_LINK')) {
      if (safeLink(item.url)) linked.add(item.url);
    }
  }
  const list = form.querySelector('#working-links');
  const linkError = form.querySelector('#link-error');
  function renderLinks() {
    list.replaceChildren();
    for (const url of linked) list.append(fileCard({type:'COMMIT_LINK',url,name:'Ссылка'},{
      onRemove() { linked.delete(url); renderLinks(); }
    }));
  }
  function addLink() {
    const text = fields.url.value.trim();
    if (!text) return true;
    const url = safeLink(text);
    if (!url) { setError(linkError,'Введите корректную ссылку http:// или https://.'); return false; }
    if (linked.size >= 100 && !linked.has(url)) { setError(linkError,'Не больше 100 ссылок.'); return false; }
    linked.add(url);
    fields.url.value = '';
    setError(linkError,null);
    renderLinks();
    return true;
  }
  form.querySelector('#add-fix-link').addEventListener('click',addLink);
  fields.url.addEventListener('keydown',event => {
    if (event.key === 'Enter') { event.preventDefault(); addLink(); }
  });
  const submit = withIcon(form.querySelector('[type=submit]'),'send');
  renderLinks();
  form.addEventListener('submit',async event => {
    event.preventDefault();
    if (!addLink()) return;
    submit.disabled = true;
    const error = form.querySelector('#fix-error');
    setError(error,null);
    try {
      await apiRequest(ticketEndpoint + '/status','POST',{
        status:'IN_REVIEW', description:fields.description.value,
        versionNumber:fields.versionNumber.value || null, links:[...linked]
      });
      await loadTicket();
    } catch (problem) {
      setError(error,problem.status === 409 ? 'Не удалось передать исправление. Проверьте статус тикета и выбранную версию.' : problem);
      submit.disabled = false;
    }
  });
  panel.append(form);
  return panel;
}

function renderFixes() {
  const slot = document.querySelector('#active-fix');
  slot.replaceChildren();
  if (fixesError) {
    const panel = element('div','panel');
    panel.append(element('p','error','Не удалось загрузить историю исправлений. Обновите страницу.'));
    const history = document.querySelector('#fix-history');
    history.replaceChildren(panel);
    document.querySelector('#history-section').hidden = false;
    return;
  }
  let selected;
  if (ticket.status === 'IN_PROGRESS' && canDevelop()) {
    slot.append(workCard());
    selected = pendingFix();
  } else if (ticket.status === 'IN_REVIEW') {
    selected = pendingFix();
    if (selected) slot.append(fixCard(selected,true));
    else {
      const panel = element('section','panel fix-card');
      panel.append(element('h2','','Исправление на проверке'),
        notice('Этот тикет был передан на проверку в старой версии. Подробности попытки не были сохранены. Результат новой проверки будет записан.','warning'));
      if (canReview()) panel.append(reviewActions(nextAttempt()));
      slot.append(panel);
    }
  } else if (ticket.status === 'CLOSED') {
    selected = acceptedFix();
    if (selected) slot.append(fixCard(selected,true));
  }
  const history = document.querySelector('#fix-history');
  const section = document.querySelector('#history-section');
  history.replaceChildren();
  const previous = fixes.filter(fix => fix.number !== selected?.number && (fix.reviewResult || fix.submittedAt));
  section.hidden = previous.length === 0;
  for (const fix of [...previous].reverse()) history.append(fixCard(fix));
}

async function showReview(accept,attempt) {
  const dialog = ticketDialog(accept ? 'Принять и закрыть' : 'Вернуть на доработку',
    ticketLabel() + ' · исправление, попытка ' + attempt,'review-dialog');
  const form = element('form','stack');
  const label = element('label','',accept ? 'Комментарий к проверке (необязательно)' : 'Что осталось не так *');
  const comment = element('textarea');
  comment.name = 'comment';
  comment.required = !accept;
  comment.placeholder = accept ? 'Как проверили исправление' : 'Опишите, что требуется исправить';
  label.append(comment);
  form.append(label);
  let picker;
  if (!accept) {
    const attachmentLabel = element('div','stack');
    attachmentLabel.style.gap = '6px';
    attachmentLabel.append(element('p','field-label','Логи и скриншоты (необязательно)'));
    picker = filePicker({compact:true});
    attachmentLabel.append(picker.node);
    form.append(attachmentLabel);
  }
  const assigneeName = member(ticket.assigneeId)?.name;
  form.append(notice(accept
    ? 'Исправление получит результат «Принято». Тикет будет закрыт, данные останутся в истории.'
    : 'Исправление получит результат «Отклонено». Тикет вернётся' + (assigneeName ? ' к ' + assigneeName : ' к ответственному') + ' со статусом «В работе».',
    accept ? 'success' : 'warning'));
  const error = element('p','error');
  error.setAttribute('role','alert');
  const controls = dialogButtons(accept ? 'Принять и закрыть' : 'Вернуть на доработку',
    accept ? 'success' : 'danger-solid',accept ? 'check' : 'return');
  controls.cancel.addEventListener('click',() => dialog.close());
  form.append(error,controls.controls);
  dialog.append(form);
  form.addEventListener('submit',async event => {
    event.preventDefault();
    if (!accept && !comment.value.trim()) { setError(error,'Укажите, что осталось не так.'); return; }
    controls.submit.disabled = true;
    setError(error,null);
    const data = {status:accept ? 'CLOSED' : 'IN_PROGRESS',reviewComment:comment.value.trim()};
    try {
      let payload = data;
      if (picker?.files.length) {
        payload = new FormData();
        payload.append('transition',new Blob([JSON.stringify(data)],{type:'application/json'}));
        for (const file of picker.files) payload.append('files',file);
      }
      await apiRequest(ticketEndpoint + '/status','POST',payload);
      dialog.close();
      await loadTicket();
    } catch (problem) { setError(error,problem); controls.submit.disabled = false; }
  });
  dialog.showModal();
}

function showReassign() {
  const dialog = ticketDialog('Переназначить ответственного',
    ticketLabel() + ' · ' + ticket.title,'assignment-dialog');
  const form = element('form','stack');
  const current = element('div','current-assignee');
  const assignee = member(ticket.assigneeId);
  current.append(element('p','field-label','Сейчас ответственный'),
    person(assignee && {...assignee,displayName:assignee.name + (assigned() ? ' (вы)' : '')}));
  const selection = element('div');
  const picker = assigneePicker('Новый ответственный',() => {},false);
  picker.setMembers(members.filter(member => member.id !== ticket.assigneeId));
  selection.append(element('p','field-label','Новый ответственный *'),picker.node);
  const label = element('label','','Причина *');
  const reason = element('textarea');
  reason.required = true;
  reason.placeholder = 'Причина переназначения';
  label.append(reason);
  const error = element('p','error');
  error.setAttribute('role','alert');
  const controls = dialogButtons('Переназначить','primary','swap');
  controls.cancel.addEventListener('click',() => dialog.close());
  form.append(current,selection,label,notice('Тикет вернётся в статус «Открыт». Новый ответственный и причина сохранятся в тикете.'),error,controls.controls);
  dialog.append(form);
  form.addEventListener('submit',async event => {
    event.preventDefault();
    if (!picker.value || !reason.value.trim()) { setError(error,'Выберите нового ответственного и укажите причину.'); return; }
    controls.submit.disabled = true;
    try {
      await apiRequest(ticketEndpoint + '/assignment','PATCH',{assigneeId:picker.value,reason:reason.value.trim()});
      dialog.close();
      await loadTicket();
    } catch (problem) { setError(error,problem); controls.submit.disabled = false; }
  });
  dialog.showModal();
}

async function changeTicket(button,path,method,data) {
  button.disabled = true;
  setError(errorNode,null);
  try { await apiRequest(ticketEndpoint + path,method,data); await loadTicket(); }
  catch (error) { setError(errorNode,error); button.disabled = false; }
}

async function loadTicket() {
  if (!projectId || !ticketNumber) { setError(errorNode,'Не указан тикет.'); return; }
  setError(errorNode,null);
  try {
    fixesError = null;
    [ticket,project,members,versions,expectedResult,attachments,fixes] = await Promise.all([
      apiRequest(ticketEndpoint),
      apiRequest(projectEndpoint),
      apiRequest(projectEndpoint + '/members'),
      apiRequest(projectEndpoint + '/versions'),
      apiRequest(ticketEndpoint + '/expected-result'),
      apiRequest(ticketEndpoint + '/attachments'),
      apiRequest(ticketEndpoint + '/fixes').catch(error => { fixesError = error; return []; })
    ]);
    if (ticket.status === 'DRAFT') {
      location.replace('ticket-form.html' + ticketLink(projectId,ticketNumber)); return;
    }
    document.querySelector('#ticket-content').hidden = false;
    renderHeading();
    renderNotices();
    renderDescription();
    renderDetails();
    renderAttachments();
    renderFixes();
  } catch (error) { setError(errorNode,error); }
}

attachButton.addEventListener('click',() => fileInput.click());
fileInput.addEventListener('change',async () => {
  const selected = [...fileInput.files];
  const validation = validateFiles(selected);
  setError(attachmentError,validation);
  if (!selected.length || validation) { fileInput.value = ''; return; }
  attachButton.disabled = true;
  try {
    await uploadTicketFiles(ticketEndpoint,selected);
    attachments = await apiRequest(ticketEndpoint + '/attachments');
    renderAttachments();
  } catch (error) { setError(attachmentError,error); }
  finally { fileInput.value = ''; attachButton.disabled = false; }
});

sessionReady.then(current => { if (current) { user = current; loadTicket(); } });
