const form = document.querySelector('#ticket-form');
const fields = form.elements;
const save = document.querySelector('#save-ticket');
const errorNode = document.querySelector('#editor-error');
const deleteButton = document.querySelector('#delete-draft');
const projectHint = document.querySelector('#project-hint');
const existingProject = ticketQuery.get('projectId');
let savedNumber = ticketQuery.get('number');
let currentUser;
let existingTicket;
let projects = [];
let members = [];
let attachments = [];
let editable = false;
let developerEdit = false;

const picker = assigneePicker('Ответственный');
picker.disabled = true;
document.querySelector('#editor-assignee').append(picker.node);
const files = filePicker();
document.querySelector('#file-picker').append(files.node);

function renderPriority() {
  const group = document.querySelector('#priorities');
  for (const [key, name] of Object.entries(priorityNames)) {
    const label = element('label');
    const radio = element('input');
    radio.type = 'radio'; radio.name = 'priority'; radio.value = key;
    radio.checked = key === 'MEDIUM';
    label.append(radio,priorityLabel(key));
    group.append(label);
  }
}
renderPriority();

function selectedProject() {
  return projects.find(project => project.id === fields.projectId.value);
}

function updateOptions() {
  const project = selectedProject();
  const versions = project?.versions || [];
  const previous = fields.versionId.value;
  fields.versionId.replaceChildren(new Option(project ? 'Не выбрана' : 'Сначала выберите проект',''));
  for (const version of [...versions].sort((a,b) => b.number.localeCompare(a.number,'ru',{numeric:true}))) {
    fields.versionId.add(new Option(version.number,version.number));
  }
  if (versions.some(version => version.number === previous)) fields.versionId.value = previous;
  fields.versionId.disabled = !project || developerEdit;
  members = project?.members || [];
  picker.setMembers(members);
  picker.disabled = !project || developerEdit;
  updateStatus();
}

function updateStatus() {
  let status = existingTicket?.status;
  if (!developerEdit) status = fields.title.value.trim() && fields.projectId.value ? 'OPEN' : 'DRAFT';
  document.querySelector('#editor-status').replaceChildren(statusBadge(status || 'DRAFT'));
  const slot = document.querySelector('#editor-status-note');
  if (developerEdit) slot.replaceChildren(notice('Статус тикета не изменится. Можно уточнить описание и шаги воспроизведения.'));
  else if (!fields.projectId.value) slot.replaceChildren(notice('Выберите проект, чтобы сохранить тикет. Без названия он останется черновиком, который видите вы и тимлид.'));
  else if (!fields.title.value.trim()) slot.replaceChildren(notice('Пока не заполнено название, тикет сохранится как черновик.'));
  else slot.replaceChildren(notice('Название и проект заполнены — тикет станет открытым и появится в списке разработчиков.', 'success'));
  if (fields.projectId.value) {
    fields.projectId.classList.remove('invalid');
    projectHint.hidden = true;
  }
}

function editorData() {
  const date = fields.deadline.value;
  const unchangedDate = date && date === localDateInput(existingTicket?.deadline);
  return {
    title: fields.title.value.trim(), description: fields.description.value,
    steps: fields.steps.value, expectedResult: fields.expectedResult.value,
    priority: fields.priority.value || null, versionNumber: fields.versionId.value || null,
    assigneeId: picker.value || null,
    deadline: date ? (unchangedDate ? existingTicket.deadline : new Date(date + 'T23:59:59').toISOString()) : null,
    reason: fields.reason.value.trim()
  };
}

function renderAttachments() {
  const list = document.querySelector('#saved-files');
  list.replaceChildren();
  const endpoint = ticketUrl(fields.projectId.value, savedNumber);
  for (const attachment of attachments.filter(file => !file.fixNumber)) {
    list.append(fileCard(attachment, {
      endpoint, members,
      onRemove: editable ? async () => {
        if (!confirm('Удалить вложение ' + attachment.name + '?')) return;
        try {
          await apiRequest(endpoint + '/attachments/' + attachment.number, 'DELETE');
          attachments = attachments.filter(file => file.number !== attachment.number);
          renderAttachments();
        } catch (error) { setError(errorNode,error); }
      } : undefined
    }));
  }
}

async function initialize() {
  currentUser = await sessionReady;
  if (!currentUser) return;
  const permissions = rolePermissions(currentUser.role);
  try {
    projects = await apiRequest('/api/v1/projects');
    for (const project of projects) fields.projectId.add(new Option(project.project_name,project.id));
    if (savedNumber && existingProject) {
      const endpoint = ticketUrl(existingProject, savedNumber);
      const [ticket, expectedResult, uploaded] = await Promise.all([
        apiRequest(endpoint), apiRequest(endpoint + '/expected-result'), apiRequest(endpoint + '/attachments')
      ]);
      existingTicket = ticket;
      attachments = uploaded;
      fields.projectId.value = existingProject;
      fields.projectId.disabled = true;
      developerEdit = currentUser.role === 'DEVELOPER' && ticket.assigneeId === currentUser.id && ticket.status === 'IN_PROGRESS';
      const authorEdit = ['DRAFT','OPEN'].includes(ticket.status) && (permissions.lead || currentUser.id === ticket.creatorId);
      editable = developerEdit || authorEdit;
      fields.title.value = ticket.title || '';
      fields.description.value = ticket.description || '';
      fields.steps.value = ticket.stepsToReproduce || '';
      fields.expectedResult.value = expectedResult || '';
      fields.priority.value = ticket.priority || '';
      fields.deadline.value = localDateInput(ticket.deadline);
      fields.reason.value = ticket.planningReason || '';
      updateOptions();
      fields.versionId.value = ticket.versionNumber || '';
      picker.value = ticket.assigneeId || '';
      const header = document.querySelector('#editor-meta');
      header.replaceChildren(element('span','', 'BT-' + ticket.number),statusBadge(ticket.status));
      document.querySelector('#editor-title').textContent = ticket.status === 'DRAFT' ? 'Редактирование черновика' : 'Редактирование тикета';
      const author = members.find(member => member.id === ticket.creatorId)?.name;
      document.querySelector('#editor-subtitle').textContent = [
        author ? 'Создал ' + author : '', formatDate(ticket.createdAt),
        ticket.status === 'DRAFT' ? 'черновик виден автору и тимлиду' : selectedProject()?.project_name
      ].filter(Boolean).join(' · ');
      deleteButton.hidden = ticket.status !== 'DRAFT' || !authorEdit;
      if (!deleteButton.hidden) document.querySelector('#required-note').hidden = true;
      if (developerEdit) {
        ['title','deadline','reason'].forEach(name => fields[name].disabled = true);
        for (const radio of document.querySelectorAll('[name="priority"]')) radio.disabled = true;
      }
      document.querySelector('#cancel-editor').href = ticket.status === 'DRAFT'
        ? '/index.html' : 'ticket.html' + ticketLink(existingProject,savedNumber);
    } else {
      if (existingProject && !savedNumber) fields.projectId.value = existingProject;
      editable = permissions.createTicket;
      updateOptions();
    }
    if (!editable) {
      for (const control of form.querySelectorAll('input,textarea,select,button')) control.disabled = true;
      picker.disabled = true;
      setError(errorNode,'Изменять этот тикет нельзя.');
    }
    save.disabled = !editable;
    renderAttachments();
    updateStatus();
  } catch (error) { setError(errorNode,error); }
}

async function saveTicket(event) {
  event.preventDefault();
  if (!editable) return;
  const projectId = fields.projectId.value;
  if (!projectId) {
    fields.projectId.classList.add('invalid');
    projectHint.hidden = false;
    return;
  }
  const data = editorData();
  if (!developerEdit && !!data.deadline !== !!data.reason) {
    setError(errorNode, 'Дедлайн и основание планирования указываются вместе.');
    return;
  }
  if (existingTicket?.status === 'OPEN' && !data.title) {
    setError(errorNode, 'У открытого тикета должно быть название.');
    return;
  }
  save.disabled = true;
  setError(errorNode,null);
  let ticketSaved = false;
  try {
    const result = await apiRequest(ticketUrl(projectId, savedNumber), savedNumber ? 'PATCH' : 'POST', data);
    savedNumber ||= String(result.number);
    ticketSaved = true;
    fields.projectId.disabled = true;
    const query = ticketLink(projectId, savedNumber);
    history.replaceState(null,'','ticket-form.html' + query);
    await uploadTicketFiles(ticketUrl(projectId,savedNumber), files.files);
    files.clear();
    location.href = data.title ? 'ticket.html' + query : '/index.html';
  } catch (error) {
    setError(errorNode, ticketSaved ? 'Тикет сохранён, но загрузка вложений не удалась. Повторите сохранение. ' + error.message : error);
    save.disabled = false;
  }
}

function deleteDraft() {
  if (!existingTicket || existingTicket.status !== 'DRAFT') return;
  const dialog = ticketDialog('Удалить черновик BT-' + savedNumber + '?');
  const content = element('div','stack');
  content.append(element('p','muted','Черновик и его вложения будут удалены без возможности восстановления.'),
    notice('Удалить можно только черновик. Опубликованный тикет не удаляется — его закрывают после проверки исправления.','warning'));
  const controls = dialogButtons('Удалить','danger-solid','trash');
  controls.submit.type = 'button';
  controls.cancel.addEventListener('click',() => dialog.close());
  const error = element('p','error');
  error.setAttribute('role','alert');
  content.append(error,controls.controls);
  dialog.append(content);
  controls.submit.addEventListener('click',async () => {
    controls.submit.disabled = true;
    try {
      await apiRequest(ticketUrl(fields.projectId.value,savedNumber),'DELETE');
      location.href = '/index.html';
    } catch (problem) { setError(error,problem); controls.submit.disabled = false; }
  });
  dialog.showModal();
}

withIcon(save,'check');
withIcon(deleteButton,'trash').addEventListener('click',deleteDraft);
fields.projectId.addEventListener('change',() => { picker.value = ''; updateOptions(); });
fields.projectId.addEventListener('invalid',() => {
  fields.projectId.classList.add('invalid');
  projectHint.hidden = false;
});
fields.title.addEventListener('input',updateStatus);
form.addEventListener('submit',saveTicket);
initialize();
