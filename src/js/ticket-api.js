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
  HIGH: 'Высокий'
};
const ASSIGNEE_ROLES = ['DEVELOPER', 'TEAM_LEAD', 'SUPERUSER'];

function ticketUrl(project, number) {
  const collection = '/api/v1/projects/' + encodeURIComponent(project) + '/tickets';
  return number ? collection + '/' + number : collection;
}

function ticketLink(project, number) {
  return '?projectId=' + encodeURIComponent(project) + '&number=' + number;
}

async function requestApi(url, method = 'GET', data) {
  const response = await fetch(url, {
    method,
    headers: data ? { 'Content-Type': 'application/json' } : {},
    body: data ? JSON.stringify(data) : undefined
  });
  if (!response.ok) throw new Error();
  if (response.status === 204) return;
  const contentType = response.headers.get('content-type');
  return contentType?.includes('application/json') ? response.json() : response.text();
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
  const response = await fetch(endpoint + '/attachments', { method: 'POST', body: data });
  if (!response.ok) throw new Error();
}
