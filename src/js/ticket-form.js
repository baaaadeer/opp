const projectSelect = document.querySelector('[name=projectId]');
const versionSelect = document.querySelector('[name=versionId]');
const projectError = document.querySelector('#ticket-project-error');
const fields = Object.fromEntries(
  Array.from(document.querySelectorAll('main [name]'), field => [field.name, field])
);
const save = document.querySelector('#save-ticket');
const deleteLink = document.querySelector('main [href="#delete"]');
const existingNumber = ticketQuery.get('number');
const existingProject = ticketQuery.get('projectId');
const DEVELOPER_READ_ONLY_FIELDS = ['title', 'versionId', 'priority', 'assigneeId', 'deadline', 'reason'];

let savedNumber = existingNumber;
let versionRequest = 0;

async function loadOptions(path) {
  const response = await fetch('/api/v1/projects' + path);
  if (!response.ok) throw new Error();
  return response.json();
}

async function loadProjects() {
  try {
    const projects = await loadOptions('');
    for (const project of projects) {
      projectSelect.add(new Option(project.project_name, project.id));
    }
  } catch {
    return;
  }
}

async function loadVersions() {
  const request = ++versionRequest;
  const id = projectSelect.value;
  projectError.textContent = '';
  versionSelect.disabled = true;
  versionSelect.replaceChildren(new Option(id ? 'Загрузка…' : 'Сначала выберите проект', ''));
  if (!id) return;

  try {
    const versions = await loadOptions('/' + encodeURIComponent(id) + '/versions');
    if (request !== versionRequest) return;
    versionSelect.replaceChildren(new Option(versions.length ? 'Не выбрано' : 'У проекта нет версий', ''));
    for (const version of versions) {
      versionSelect.add(new Option(version.number, version.number));
    }
    versionSelect.disabled = versions.length === 0;
  } catch {
    if (request !== versionRequest) return;
    versionSelect.replaceChildren(new Option('Не выбрано', ''));
  }
}

async function loadAssignees() {
  const id = projectSelect.value;
  fields.assigneeId.replaceChildren(new Option('Не назначен',''));
  if (!id) return;
  try {
    const members = await loadOptions('/' + encodeURIComponent(id) + '/members');
    if (projectSelect.value === id) fields.assigneeId.append(...developerOptions(members));
  } catch {
    return;
  }
}
async function initializeEditor() {
  save.disabled = true;
  try {
    const user = await requestApi('/api/v1/me');
    const permissions = rolePermissions(user.role);
    await loadProjects();
    if (!existingNumber || !existingProject) {
      if (!permissions.createTicket) {
        save.hidden = true;
        location.replace('../../index.html');
        return;
      }
      save.disabled = false;
      return;
    }
    const url = ticketUrl(existingProject, existingNumber);
    const [ticket, expectedResult] = await Promise.all([
      requestApi(url),
      requestApi(url + '/expected-result')
    ]);
    projectSelect.value = existingProject;
    projectSelect.disabled = true;
    await Promise.all([loadVersions(),loadAssignees()]);
    const values = {
      title: ticket.title,
      description: ticket.description,
      steps: ticket.stepsToReproduce,
      expectedResult,
      priority: ticket.priority,
      versionId: ticket.versionNumber,
      assigneeId: ticket.assigneeId,
      deadline: ticket.deadline?.slice(0, 10),
      reason: ticket.planningReason
    };
    for (const [key, value] of Object.entries(values)) {
      fields[key].value = value ?? '';
    }
    document.querySelector('h1').textContent = 'Редактировать тикет';
    deleteLink.hidden = ticket.status !== 'DRAFT' || !(permissions.lead || user.id === ticket.creatorId);
    const developerEdit = user.role === 'DEVELOPER'
      && ticket.assigneeId === user.id
      && ticket.status === 'IN_PROGRESS';
    const authorEdit = ['DRAFT', 'OPEN'].includes(ticket.status)
      && (permissions.lead || user.id === ticket.creatorId);
    if (developerEdit) {
      for (const key of DEVELOPER_READ_ONLY_FIELDS) {
        fields[key].disabled = true;
      }
    }
    save.hidden = !(developerEdit || authorEdit);
    save.disabled = save.hidden;
  } catch {
    return;
  }
}

async function saveTicket() {
  if (!projectSelect.value) {
    projectError.textContent = 'Выберите проект.';
    return;
  }
  save.disabled = true;
  projectError.textContent = '';
  try {
    const project = projectSelect.value;
    const result = await requestApi(ticketUrl(project, savedNumber), savedNumber ? 'PATCH' : 'POST', {
      title: fields.title.value,
      description: fields.description.value,
      steps: fields.steps.value,
      expectedResult: fields.expectedResult.value,
      priority: fields.priority.value || null,
      versionNumber: versionSelect.value || null,
      assigneeId: fields.assigneeId.value || null,
      deadline: fields.deadline.value ? new Date(fields.deadline.value + 'T23:59:59').toISOString() : null,
      reason: fields.reason.value
    });
    savedNumber ||= result.number;
    projectSelect.disabled = true;
    const query = ticketLink(project, savedNumber);
    history.replaceState(null, '', 'ticket-form.html' + query);
    await uploadTicketFiles(ticketUrl(project, savedNumber), fields.attachments.files);
    location.href = 'ticket.html' + query;
  } catch {
    save.disabled = false;
  }
}

async function deleteDraft() {
  try {
    await requestApi(ticketUrl(existingProject, existingNumber), 'DELETE');
    location.href = '../../index.html';
  } catch {
    return;
  }
}

for (const [value, label] of Object.entries(priorityNames)) {
  fields.priority.add(new Option(label, value));
}
versionSelect.disabled = true;
deleteLink.hidden = true;
projectSelect.addEventListener('change', loadVersions);
projectSelect.addEventListener('change', loadAssignees);
save.addEventListener('click', saveTicket);
document.querySelector('#delete button.danger').addEventListener('click', deleteDraft);
initializeEditor();
