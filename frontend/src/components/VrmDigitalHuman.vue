<script setup>
import * as THREE from 'three'
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js'
import { VRMLoaderPlugin, VRMUtils } from '@pixiv/three-vrm'
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'

const props = defineProps({
  mode: { type: String, default: '2D' },
  speaking: { type: Boolean, default: false }
})

const canvasRef = ref(null)
const loading = ref(true)
const loadError = ref('')
let renderer
let scene
let camera
let vrm
let animationFrame
let resizeObserver
let clock
let baseY = 0
let lastBlinkAt = 0
let blinkUntil = 0

function createCamera(width, height) {
  const aspect = Math.max(width / Math.max(height, 1), .5)
  if (props.mode === '2D') {
    camera = new THREE.OrthographicCamera(-1.18 * aspect, 1.18 * aspect, 1.18, -1.18, .1, 20)
    camera.position.set(0, 1.12, 4)
  } else {
    // Keep the head and shoulders in frame even for the taller VRoid rig.
    // The tighter REAL lens still feels like a portrait, while 3D leaves
    // enough room for the holographic ring and upper body.
    camera = new THREE.PerspectiveCamera(props.mode === 'REAL' ? 30 : 32, aspect, .1, 20)
    camera.position.set(0, 1.16, props.mode === 'REAL' ? 3.85 : 3.95)
  }
  // The CC0 VRM assets are authored with their feet around Y=0. Keep the
  // camera focused on the chest instead of using a fixed upper-body offset.
  // This also prevents a model with a different rig height from falling
  // below the viewport.
  camera.lookAt(0, 1.02, 0)
}

function resize() {
  if (!renderer || !canvasRef.value) return
  const width = canvasRef.value.clientWidth || 220
  const height = canvasRef.value.clientHeight || 250
  renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2))
  renderer.setSize(width, height, false)
  createCamera(width, height)
}

function applyMode() {
  if (!renderer || !canvasRef.value) return
  resize()
  if (vrm) vrm.scene.rotation.y = props.mode === '2D' ? Math.PI : Math.PI + .08
}

function setExpression(name, value) {
  vrm?.expressionManager?.setValue(name, value)
}

function updateExpressions(elapsed) {
  if (!vrm?.expressionManager) return
  const blinkGap = props.mode === '2D' ? 5.2 : 5.8
  if (!blinkUntil && elapsed - lastBlinkAt > blinkGap) {
    lastBlinkAt = elapsed
    blinkUntil = elapsed + .14
  }
  setExpression('blink', blinkUntil && elapsed < blinkUntil ? 1 : 0)
  if (blinkUntil && elapsed >= blinkUntil) blinkUntil = 0
  const mouth = props.speaking ? .28 + Math.abs(Math.sin(elapsed * 14)) * .58 : 0
  setExpression('aa', mouth)
  setExpression('ih', props.speaking ? Math.abs(Math.sin(elapsed * 9)) * .2 : 0)
}

function animate() {
  animationFrame = requestAnimationFrame(animate)
  const elapsed = clock.getElapsedTime()
  const delta = clock.getDelta()
  if (vrm) {
    vrm.scene.position.y = baseY + Math.sin(elapsed * 1.3) * .018
    updateExpressions(elapsed)
    vrm.update(delta)
  }
  renderer?.render(scene, camera)
}

async function loadAvatar() {
  loading.value = true
  loadError.value = ''
  const loader = new GLTFLoader()
  loader.register(parser => new VRMLoaderPlugin(parser))
  try {
    const gltf = await loader.loadAsync('/assets/avatar-anime-girl.vrm')
    vrm = gltf.userData.vrm
    if (!vrm) throw new Error('VRM 模型未提供可用的人形数据')
    VRMUtils.rotateVRM0(vrm)
    vrm.scene.rotation.y = Math.PI
    vrm.scene.scale.setScalar(1.3)
    const box = new THREE.Box3().setFromObject(vrm.scene)
    // Align the lowest visible vertex to the stage floor. Centering the
    // whole box around zero makes some VRM rigs disappear below the camera.
    baseY = -box.min.y + .02
    vrm.scene.position.y = baseY
    scene.add(vrm.scene)
    loading.value = false
    applyMode()
  } catch (error) {
    loadError.value = 'VRM 模型加载失败，请检查本地模型文件'
    loading.value = false
    console.error(error)
  }
}

onMounted(async () => {
  const canvas = canvasRef.value
  renderer = new THREE.WebGLRenderer({ canvas, alpha: true, antialias: true })
  renderer.outputColorSpace = THREE.SRGBColorSpace
  renderer.toneMapping = THREE.ACESFilmicToneMapping
  renderer.toneMappingExposure = 1.1
  scene = new THREE.Scene()
  scene.add(new THREE.HemisphereLight(0xbcdcff, 0x071426, 1.8))
  const keyLight = new THREE.DirectionalLight(0xc7fbff, 2.4)
  keyLight.position.set(1.4, 2.8, 3.2)
  scene.add(keyLight)
  const rimLight = new THREE.DirectionalLight(0x7888ff, 1.9)
  rimLight.position.set(-2.4, 1.3, -1.8)
  scene.add(rimLight)
  clock = new THREE.Clock()
  resizeObserver = new ResizeObserver(resize)
  resizeObserver.observe(canvas)
  resize()
  await loadAvatar()
  animate()
})

watch(() => props.mode, applyMode)

onBeforeUnmount(() => {
  if (animationFrame) cancelAnimationFrame(animationFrame)
  resizeObserver?.disconnect()
  if (vrm) VRMUtils.deepDispose(vrm.scene)
  renderer?.dispose()
})
</script>

<template>
  <div class="vrm-human-shell" :class="['vrm-mode-' + mode.toLowerCase(), { 'is-speaking': speaking }]">
    <canvas ref="canvasRef" class="vrm-human-canvas" aria-hidden="true"></canvas>
    <div v-if="loading" class="vrm-human-status">正在载入 CC0 VRM 数字人…</div>
    <div v-if="loadError" class="vrm-human-status is-error">{{ loadError }}</div>
    <div class="vrm-human-rim"></div>
  </div>
</template>
