const ticketQuery = new URLSearchParams(location.search);
const statusNames = {
  DRAFT: 'Черновик',
  OPEN: 'Открыт',
  IN_PROGRESS: 'В работе',
  IN_REVIEW: 'На проверке',
  CLOSED: 'Закрыт'
};
const priorityNames = {
  LOW: 'Низкий',
  MEDIUM: 'Средний',
  HIGH: 'Высокий',
  CRITICAL: 'Критический'
};
const ASSIGNEE_ROLES = ['DEVELOPER', 'TEAM_LEAD', 'SUPERUSER'];

function ticketUrl(project, number) {
  const collection = '/api/v1/projects/' + encodeURIComponent(project) + '/tickets';
  return number ? collection + '/' + number : collection;
}

function ticketLink(project, number) {
  return '?projectId=' + encodeURIComponent(project) + '&number=' + number;
}

function requestApi(url, method = 'GET', data) {
  return apiRequest(url, method, data);
}

function developerOptions(members) {
  return members
    .filter(member => ASSIGNEE_ROLES.includes(member.role))
    .map(member => new Option(member.name, member.id));
}

async function uploadTicketFiles(endpoint, files) {
  if (!files.length) return;
  const data = new FormData();
  for (const file of files) {
    data.append('files', file);
  }
  await apiRequest(endpoint + '/attachments', 'POST', data);
}

function statusBadge(status) {
  return badge(statusNames[status] || status, status);
}

function priorityLabel(priority) {
  return priority
    ? element('span', 'priority-label ' + priority.toLowerCase(), priorityNames[priority] || priority)
    : element('span', 'subtle', '—');
}

function overdue(ticket) {
  return ticket.deadline && !['CLOSED', 'DRAFT'].includes(ticket.status)
    && new Date(ticket.deadline).getTime() < Date.now();
}
