const form = document.querySelector('#login');
const submit = form.querySelector('button');

form.addEventListener('submit', async event => {
  event.preventDefault();
  submit.disabled = true;

  const fields = new FormData(form);

  try {
    const response = await fetch('/api/v1/session', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        email: fields.get('email').trim(),
        password: fields.get('password')
      })
    });

    if (response.ok) {
      location.replace('/index.html');
      return;
    }

  } catch {
    return;
  } finally {
    submit.disabled = false;
  }

});
