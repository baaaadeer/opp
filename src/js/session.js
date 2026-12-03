function rolePermissions(role) {
  const lead = ['TEAM_LEAD','SUPERUSER'].includes(role);
  return {
    lead,
    createProject: lead,
    createTicket: lead || role === 'TESTER',
    develop: lead || role === 'DEVELOPER',
    review: lead || role === 'TESTER'
  };
}

(() => {
  const account = document.querySelector('.account');
  if (!account) return;
  fetch('/api/v1/me').then(async response => {
    if (response.status === 401) {
      location.replace('/login.html');
      return;
    }
    if (!response.ok) return;
    const user = await response.json();
    const permissions = rolePermissions(user.role);
    for (const element of document.querySelectorAll('[data-permission]')) {
      element.hidden = !permissions[element.dataset.permission];
    }
    const profile = account.querySelector('a');
    profile.textContent = user.name;
    const exit = document.createElement('button');
    exit.type = 'button';
    exit.className = 'button';
    exit.textContent = 'Выйти';
    exit.addEventListener('click', async () => {
      const result = await fetch('/api/v1/session',{method:'DELETE'});
      if (result.ok) location.replace('/login.html');
    });
    account.append(' ',exit);
  }).catch(() => {});
})();
