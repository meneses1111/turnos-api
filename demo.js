const button = document.querySelector('#run')
const status = document.querySelector('#status')
const results = document.querySelector('#results')
results.firstElementChild.dataset.kind = 'conflict'

button.addEventListener('click', () => {
  button.disabled = true
  results.hidden = true
  status.textContent = 'Reproduciendo las dos solicitudes…'
  window.setTimeout(() => {
    results.hidden = false
    status.textContent = 'Resultado de la prueba: una sola reserva guardada.'
    button.disabled = false
  }, 650)
})
