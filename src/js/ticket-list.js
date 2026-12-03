const filters = document.querySelector('#filters');
const tabs = [...document.querySelectorAll('main button[aria-pressed]')];
const scopes = ['all', 'createdByMe', 'assignedToMe', 'drafts'];
const rows = document.querySelector('tbody');
const emptyRow = rows.firstElementChild;
let queryVersion = 0;
let scope = 'all';

async function loadTickets() {
  const version = ++queryVersion;
  const params = new URLSearchParams({ scope });
  for (const field of filters.querySelectorAll('[name]')) {
    if (field.value) params.set(field.name, field.value);
  }
  try {
    const data = await requestApi('/api/v1/tickets?' + params);
    if (version !== queryVersion) return;
    rows.replaceChildren();
    if (!data.items.length) rows.append(emptyRow);
    for (const ticket of data.items) {
      const row = rows.insertRow();
      row.insertCell().textContent = 'BT-' + ticket.number;
      const link = document.createElement('a');
      link.href = 'src/pages/ticket.html' + ticketLink(ticket.projectId, ticket.number);
      link.textContent = ticket.title || 'Черновик';
      row.insertCell().append(link);
      const values = [
        priorityNames[ticket.priority],
        [ticket.projectName, ticket.versionNumber].filter(Boolean).join(' · '),
        statusNames[ticket.status],
        ticket.assigneeName,
        ticket.deadline && new Date(ticket.deadline).toLocaleDateString('ru')
      ];
      for (const value of values) {
        row.insertCell().textContent = value || '—';
      }
    }
    document.querySelector('#count').textContent = data.total;
  } catch {
    return;
  }
}

for (const [index,tab] of tabs.entries()) {
  tab.addEventListener('click',() => {
    scope = scopes[index];
    for (const button of tabs) {
      button.classList.toggle('active',button === tab);
      button.setAttribute('aria-pressed',String(button === tab));
    }
    loadTickets();
  });
}
for (const [name,options] of Object.entries({status:statusNames,priority:priorityNames})) {
  const select = filters.querySelector('[name=' + name + ']');
  for (const [value,label] of Object.entries(options)) select.add(new Option(label,value));
}
filters.addEventListener('input',loadTickets);
filters.querySelector('[type=reset]').addEventListener('click',() => {
  for (const field of filters.querySelectorAll('[name]')) field.value = '';
  loadTickets();
});
requestApi('/api/v1/projects').then(projects => {
  const select = filters.querySelector('[name=projectId]');
  for (const project of projects) select.add(new Option(project.project_name,project.id));
}).catch(() => {});
requestApi('/api/v1/users').then(users => {
  filters.querySelector('[name=assigneeId]').append(...developerOptions(users));
}).catch(() => {});
loadTickets();
