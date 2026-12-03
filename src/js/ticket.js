const projectId = ticketQuery.get('projectId');
const ticketNumber = ticketQuery.get('number');
const ticketEndpoint = ticketUrl(projectId, ticketNumber);
const projectEndpoint = '/api/v1/projects/' + encodeURIComponent(projectId);

const STATUS_ACTIONS = {
  OPEN: [{ status: 'IN_PROGRESS', label: 'Взять в работу' }],
  IN_PROGRESS: [{ status: 'IN_REVIEW', label: 'Отправить на проверку' }],
  IN_REVIEW: [
    { status: 'IN_PROGRESS', label: 'Вернуть в работу' },
    { status: 'CLOSED', label: 'Закрыть тикет' }
  ]
};

const elements = {
  title: document.querySelector('main h1'),
  badge: document.querySelector('main .badge'),
  editLink: document.querySelector('main a[href^="ticket-form.html"]'),
  detailFields: document.querySelectorAll('main dd'),
  descriptionFields: document.querySelectorAll('main .multiline'),
  error: document.querySelector('#ticket-error'),
  controls: document.querySelector('#ticket-actions'),
  statusActions: document.querySelector('#status-actions'),
  assignee: document.querySelector('#ticket-assignee'),
  assignButton: document.querySelector('#assign-ticket'),
  reasonLabel: document.querySelector('#assignment-reason'),
  reasonInput: document.querySelector('#assignment-reason textarea'),
  attachments: document.querySelector('#attachments'),
  fileControl: document.querySelector('#attach-control'),
  fileInput: document.querySelector('#attach-files'),
  linkForm: document.querySelector('#attach-link'),
  linkInput: document.querySelector('#attach-link input'),
  linkSubmit: document.querySelector('#attach-link button')
};

async function loadTicket() {
  if (!projectId || !ticketNumber) {
    return;
  }

  const [ticket, project, members, expectedResult, user, attachments] = await Promise.all([
    requestApi(ticketEndpoint),
    requestApi(projectEndpoint),
    requestApi(projectEndpoint + '/members'),
    requestApi(ticketEndpoint + '/expected-result'),
    requestApi('/api/v1/me'),
    requestApi(ticketEndpoint + '/attachments')
  ]);

  const permissions = rolePermissions(user.role);
  renderDetails(ticket, project, members, expectedResult);
  renderActions(ticket, members, user, permissions);
  renderAttachments(attachments);

  elements.fileControl.hidden = ticket.status === 'CLOSED';
  elements.linkForm.hidden = ticket.status !== 'IN_PROGRESS' || !permissions.develop;
}

function renderDetails(ticket, project, members, expectedResult) {
  elements.title.textContent = ticket.title || 'Черновик';
  elements.badge.textContent = 'BT-' + ticket.number;

  const assigneeName = members.find(member => member.id === ticket.assigneeId)?.name;
  const deadline = ticket.deadline ? new Date(ticket.deadline).toLocaleDateString('ru') : null;
  const details = [
    statusNames[ticket.status],
    priorityNames[ticket.priority],
    project.name,
    ticket.versionNumber,
    assigneeName,
    deadline
  ];

  elements.detailFields.forEach((field, index) => {
    field.textContent = details[index] || '—';
  });

  const description = [ticket.description, ticket.stepsToReproduce, expectedResult];
  elements.descriptionFields.forEach((field, index) => {
    field.textContent = description[index] || '';
  });
}

function renderActions(ticket, members, user, permissions) {
  const assignedToUser = ticket.assigneeId === user.id;
  const canEditAsAuthor = ['OPEN', 'DRAFT'].includes(ticket.status)
    && (permissions.lead || user.id === ticket.creatorId);
  const canEditAsDeveloper = user.role === 'DEVELOPER'
    && assignedToUser
    && ticket.status === 'IN_PROGRESS';

  elements.editLink.href = 'ticket-form.html' + ticketLink(projectId, ticketNumber);
  elements.editLink.hidden = !(canEditAsAuthor || canEditAsDeveloper);

  elements.assignee.replaceChildren(
    new Option('Выберите ответственного', ''),
    ...developerOptions(members)
  );
  elements.assignee.value = ticket.assigneeId || '';
  elements.controls.hidden = ['CLOSED', 'DRAFT'].includes(ticket.status);
  elements.reasonLabel.hidden = user.role !== 'DEVELOPER';

  const canDoDeveloperAction = permissions.develop
    && (permissions.lead || assignedToUser || (ticket.status === 'OPEN' && !ticket.assigneeId));
  const canChangeStatus = ticket.status === 'IN_REVIEW' ? permissions.review : canDoDeveloperAction;

  elements.statusActions.replaceChildren();
  if (!canChangeStatus) {
    return;
  }

  for (const { status, label } of STATUS_ACTIONS[ticket.status] || []) {
    const button = document.createElement('button');
    button.textContent = label;
    button.addEventListener('click', () => changeTicket('/status', 'POST', { status }));
    elements.statusActions.append(button);
  }
}

function renderAttachments(attachments) {
  elements.attachments.previousElementSibling.hidden = attachments.length > 0;
  elements.attachments.replaceChildren();

  for (const attachment of attachments) {
    const item = document.createElement('li');
    const link = document.createElement('a');
    const isCommitLink = attachment.type === 'COMMIT_LINK' && /^https?:\/\//i.test(attachment.url);
    link.href = isCommitLink
      ? attachment.url
      : ticketEndpoint + '/attachments/' + attachment.number;
    link.textContent = attachment.name;
    item.append(link);
    elements.attachments.append(item);
  }
}

async function changeTicket(path, method, data) {
  const buttons = [...elements.controls.querySelectorAll('button')];
  for (const button of buttons) {
    button.disabled = true;
  }
  elements.error.textContent = '';

  try {
    await requestApi(ticketEndpoint + path, method, data);
    await loadTicket();
  } catch {
    return;
  } finally {
    for (const button of buttons) {
      button.disabled = false;
    }
  }
}

function assignTicket() {
  const assigneeId = elements.assignee.value;
  const reason = elements.reasonInput.value.trim();

  if (!assigneeId || (!elements.reasonLabel.hidden && !reason)) {
    elements.error.textContent = 'Выберите ответственного и укажите причину, если она требуется.';
    return;
  }

  return changeTicket('/assignment', 'PATCH', { assigneeId, reason });
}

async function attachFiles() {
  elements.fileInput.disabled = true;

  try {
    await uploadTicketFiles(ticketEndpoint, elements.fileInput.files);
    elements.fileInput.value = '';
    await loadTicket();
  } catch {
    return;
  } finally {
    elements.fileInput.disabled = false;
  }
}

async function attachCommitLink(event) {
  event.preventDefault();
  elements.linkSubmit.disabled = true;

  try {
    await requestApi(ticketEndpoint + '/attachments', 'POST', { url: elements.linkInput.value });
    elements.linkForm.reset();
    await loadTicket();
  } catch {
    return;
  } finally {
    elements.linkSubmit.disabled = false;
  }
}

elements.assignButton.addEventListener('click', assignTicket);
elements.fileInput.addEventListener('change', attachFiles);
elements.linkForm.addEventListener('submit', attachCommitLink);
loadTicket().catch(() => {});
