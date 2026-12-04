const form = document.querySelector('#login');
const submit = form.querySelector('button');
const error = form.querySelector('.error');

form.addEventListener('submit', async event => {
  event.preventDefault();
  error.textContent = '';
  submit.disabled = true;
  const fields = new FormData(form);
  try {
    const response = await fetch('/api/v1/session', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: fields.get('email').trim(), password: fields.get('password') })
    });
    if (response.ok) {
      location.replace('/index.html');
      return;
    }
    error.textContent = response.status === 401
      ? 'Неверный email или пароль.'
      : 'Не удалось войти. Проверьте введённые данные.';
  } catch {
    error.textContent = 'Не удалось подключиться к серверу.';
  } finally {
    submit.disabled = false;
  }
});
