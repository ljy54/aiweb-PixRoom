const controls = document.querySelector('#viewer-controls')
const scene = document.querySelector('#scene')
const image = document.querySelector('#scene-image')
const label = document.querySelector('#world-label')
const note = document.querySelector('#scene-note')
const pet = document.querySelector('#pet')

const worlds = {
  home: ['小屋', '木地板、夜灯和一扇能看见月亮的窗。'],
  garden: ['花园', '从小屋出来，沿小路走到花坛和长椅旁。'],
  beach: ['海边', '听一会儿浪声，看看码头和沙滩上的贝壳。'],
}
const phases = { day: '白天', dusk: '黄昏', night: '夜晚', rain: '下雨' }
const forms = { humanoid: '人形', whale: '鲸形' }

controls.addEventListener('change', () => {
  const selection = new FormData(controls)
  const world = selection.get('world')
  const phase = selection.get('phase')
  const form = selection.get('form')
  const [location, description] = worlds[world]
  const sceneLabel = `${location} · ${phases[phase]}`

  image.src = `assets/scenes/${world}/static-${phase}.png`
  image.alt = sceneLabel
  scene.dataset.world = world
  scene.dataset.phase = phase
  label.textContent = sceneLabel
  note.textContent = description
  pet.dataset.form = form
  pet.setAttribute('aria-label', `${forms[form]}小鲸`)
})

controls.hidden = false
