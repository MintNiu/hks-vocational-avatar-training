<script setup>
import * as THREE from 'three'
import { onBeforeUnmount, onMounted, ref } from 'vue'

const props = defineProps({
  speaking: { type: Boolean, default: false },
  pose: { type: Array, default: () => [] },
  motionActive: { type: Boolean, default: false },
  mouthLevel: { type: Number, default: 0 }
})

const canvasRef = ref(null)
let renderer
let scene
let camera
let human
let animationFrame
let resizeObserver
let clock
let eyeLeft
let eyeRight
let mouth
let faceGroup
let leftUpperArm
let leftLowerArm
let rightUpperArm
let rightLowerArm
let leftLeg
let rightLeg

function material(color, roughness = .62, metalness = .04) {
  return new THREE.MeshStandardMaterial({ color, roughness, metalness })
}

function limb(length, radius, color) {
  const group = new THREE.Group()
  const mesh = new THREE.Mesh(new THREE.CylinderGeometry(radius * .9, radius, length, 18), material(color))
  mesh.position.y = -length / 2
  group.add(mesh)
  return group
}

function addFace() {
  const skin = material(0xd99584, .72)
  const hairMaterial = material(0x282c4d, .48, .03)
  const face = new THREE.Group()
  faceGroup = face
  const head = new THREE.Mesh(new THREE.SphereGeometry(.59, 32, 24), skin)
  head.scale.set(.92, 1.08, .86)
  head.position.y = 2.05
  face.add(head)
  // 只保留头顶的发帽，避免半球下缘盖住眼睛和嘴巴，保证真人模式有清晰面部表情。
  const hair = new THREE.Mesh(new THREE.SphereGeometry(.61, 32, 20, 0, Math.PI * 2, 0, Math.PI * .36), hairMaterial)
  hair.scale.set(.98, 1.1, .9)
  hair.position.set(0, 2.23, .02)
  face.add(hair)
  const fringe = new THREE.Mesh(new THREE.SphereGeometry(.32, 20, 12), hairMaterial)
  fringe.scale.set(1.7, .5, .65)
  fringe.position.set(-.17, 2.42, .44)
  fringe.rotation.z = -.16
  face.add(fringe)
  const eyeWhite = material(0xfff7ef, .56)
  const leftSclera = new THREE.Mesh(new THREE.SphereGeometry(.115, 18, 12), eyeWhite)
  const rightSclera = leftSclera.clone()
  leftSclera.scale.set(1.15, .72, .65)
  rightSclera.scale.copy(leftSclera.scale)
  leftSclera.position.set(-.22, 2.12, .49)
  rightSclera.position.set(.22, 2.12, .49)
  face.add(leftSclera, rightSclera)
  const eyeMaterial = material(0x13254c, .38, .12)
  eyeLeft = new THREE.Mesh(new THREE.SphereGeometry(.052, 16, 12), eyeMaterial)
  eyeRight = eyeLeft.clone()
  eyeLeft.position.set(-.22, 2.12, .57)
  eyeRight.position.set(.22, 2.12, .57)
  face.add(eyeLeft, eyeRight)
  const eyeGlow = material(0x66efe6, .2, .25)
  const glintLeft = new THREE.Mesh(new THREE.SphereGeometry(.022, 8, 8), eyeGlow)
  const glintRight = glintLeft.clone()
  glintLeft.position.set(-.19, 2.15, .59)
  glintRight.position.set(.25, 2.15, .59)
  face.add(glintLeft, glintRight)
  mouth = new THREE.Mesh(new THREE.CircleGeometry(.13, 24), material(0x7e3c50, .82))
  mouth.position.set(0, 1.91, .53)
  mouth.scale.y = .16
  face.add(mouth)
  human.add(face)
}

function addBody() {
  const jacketMaterial = material(0x1a477b, .54, .1)
  const shirtMaterial = material(0x0a1935, .48, .16)
  const skin = material(0xd99584, .72)
  const torso = new THREE.Mesh(new THREE.BoxGeometry(1.2, 1.1, .52), jacketMaterial)
  torso.position.y = .86
  torso.scale.set(1, 1, .95)
  human.add(torso)
  const shirt = new THREE.Mesh(new THREE.ConeGeometry(.28, .72, 4), shirtMaterial)
  shirt.position.set(0, 1.02, .31)
  shirt.rotation.y = Math.PI / 4
  human.add(shirt)
  const neck = new THREE.Mesh(new THREE.CylinderGeometry(.2, .23, .28, 16), skin)
  neck.position.y = 1.52
  human.add(neck)

  leftUpperArm = limb(.56, .13, 0x244f84)
  rightUpperArm = limb(.56, .13, 0x244f84)
  leftLowerArm = limb(.5, .11, 0x326b9d)
  rightLowerArm = limb(.5, .11, 0x326b9d)
  leftUpperArm.position.set(-.68, 1.26, 0)
  rightUpperArm.position.set(.68, 1.26, 0)
  leftLowerArm.position.y = -.56
  rightLowerArm.position.y = -.56
  leftUpperArm.add(leftLowerArm)
  rightUpperArm.add(rightLowerArm)
  human.add(leftUpperArm, rightUpperArm)

  const lowerBody = new THREE.Mesh(new THREE.CylinderGeometry(.48, .58, .45, 18), jacketMaterial)
  lowerBody.position.y = .23
  human.add(lowerBody)
  leftLeg = limb(.7, .17, 0x19345f)
  rightLeg = limb(.7, .17, 0x19345f)
  leftLeg.position.set(-.29, .05, 0)
  rightLeg.position.set(.29, .05, 0)
  leftLeg.rotation.z = -.04
  rightLeg.rotation.z = .04
  human.add(leftLeg, rightLeg)
}

function getPoseAngle(start, end, fallback) {
  const from = props.pose?.[start]
  const to = props.pose?.[end]
  if (!from || !to || from.visibility < .38 || to.visibility < .38) return fallback
  // MediaPipe y 轴向下，Three.js 人像 y 轴向上，因此取反。
  return Math.atan2(-(to.y - from.y), (1 - to.x) - (1 - from.x))
}

function applyMotion(elapsed) {
  const talking = props.speaking
  const gesture = talking ? Math.sin(elapsed * 3.2) * .18 : Math.sin(elapsed * 1.25) * .06
  const gait = Math.sin(elapsed * (talking ? 3.8 : 1.6)) * (talking ? .12 : .055)
  if (props.motionActive && props.pose.length >= 17) {
    leftUpperArm.rotation.z = THREE.MathUtils.clamp(getPoseAngle(11, 13, .55) - .2, -1.2, 1.2)
    leftLowerArm.rotation.z = THREE.MathUtils.clamp(getPoseAngle(13, 15, .35) - .55, -1.4, 1.4)
    rightUpperArm.rotation.z = THREE.MathUtils.clamp(getPoseAngle(12, 14, 2.6) + .2, -1.2, 1.2)
    rightLowerArm.rotation.z = THREE.MathUtils.clamp(getPoseAngle(14, 16, 2.8) - 2.45, -1.4, 1.4)
    leftLeg.rotation.z = THREE.MathUtils.clamp(getPoseAngle(23, 25, -1.62) + 1.62, -.55, .55)
    rightLeg.rotation.z = THREE.MathUtils.clamp(getPoseAngle(24, 26, -1.52) + 1.52, -.55, .55)
    const nose = props.pose[0]
    const shoulderLeft = props.pose[11]
    const shoulderRight = props.pose[12]
    const hipLeft = props.pose[23]
    const hipRight = props.pose[24]
    if (nose && shoulderLeft && shoulderRight && hipLeft && hipRight) {
      const shoulderX = (shoulderLeft.x + shoulderRight.x) / 2
      const shoulderY = (shoulderLeft.y + shoulderRight.y) / 2
      const hipX = (hipLeft.x + hipRight.x) / 2
      faceGroup.rotation.y = THREE.MathUtils.clamp((nose.x - shoulderX) * 1.6, -.45, .45)
      faceGroup.rotation.z = THREE.MathUtils.clamp((shoulderX - hipX) * 1.1, -.35, .35)
      human.rotation.z = THREE.MathUtils.clamp((shoulderX - hipX) * -1.2, -.3, .3)
      // 头部上下姿态用 face group 的 x 轴轻微俯仰表达。
      faceGroup.rotation.x = THREE.MathUtils.clamp((nose.y - shoulderY) * -.8, -.3, .3)
    }
  } else {
    leftUpperArm.rotation.z = -.22 + gesture
    leftLowerArm.rotation.z = .46 - gesture * 1.4
    rightUpperArm.rotation.z = .22 - gesture
    rightLowerArm.rotation.z = -.46 + gesture * 1.4
    leftLeg.rotation.z = -.04 + gait
    rightLeg.rotation.z = .04 - gait
    faceGroup.rotation.x = Math.sin(elapsed * .8) * .018
    faceGroup.rotation.y = 0
    faceGroup.rotation.z = 0
    human.rotation.z = 0
  }
  leftUpperArm.rotation.y = Math.sin(elapsed * .8) * .035
  rightUpperArm.rotation.y = -Math.sin(elapsed * .8) * .035
  const blink = Math.sin(elapsed * .62) > .996 || Math.sin(elapsed * .62 + 1.7) > .999
  eyeLeft.scale.y = blink ? .08 : 1
  eyeRight.scale.y = blink ? .08 : 1
  const mouthOpen = talking ? .28 + (props.mouthLevel > .02 ? props.mouthLevel * .72 : Math.abs(Math.sin(elapsed * 13)) * .42) : .08
  mouth.scale.y = mouthOpen
  human.position.y = .06 + Math.sin(elapsed * 1.35) * .025
  human.rotation.y = Math.sin(elapsed * .5) * .045
}

function resize() {
  if (!renderer || !canvasRef.value) return
  const width = canvasRef.value.clientWidth || 232
  const height = canvasRef.value.clientHeight || 250
  renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2))
  renderer.setSize(width, height, false)
  camera.aspect = width / Math.max(height, 1)
  camera.updateProjectionMatrix()
}

function animate() {
  animationFrame = window.requestAnimationFrame(animate)
  const elapsed = clock.getElapsedTime()
  applyMotion(elapsed)
  renderer.render(scene, camera)
}

onMounted(() => {
  const canvas = canvasRef.value
  renderer = new THREE.WebGLRenderer({ canvas, alpha: true, antialias: true })
  renderer.outputColorSpace = THREE.SRGBColorSpace
  renderer.toneMapping = THREE.ACESFilmicToneMapping
  renderer.toneMappingExposure = 1.15
  scene = new THREE.Scene()
  scene.add(new THREE.HemisphereLight(0xf9d8c9, 0x071426, 1.65))
  const key = new THREE.DirectionalLight(0xffe5d0, 2.2)
  key.position.set(1.7, 3, 3.4)
  scene.add(key)
  const rim = new THREE.DirectionalLight(0x76e9e4, 1.8)
  rim.position.set(-2.4, 1.4, -2)
  scene.add(rim)
  camera = new THREE.PerspectiveCamera(31, 1, .1, 20)
  camera.position.set(0, 1.2, 5.6)
  camera.lookAt(0, 1.18, 0)
  human = new THREE.Group()
  // 采用全身取景，让真人模式的双腿也能在小尺寸演示卡片里完整露出。
  human.position.y = .06
  human.scale.setScalar(.72)
  addBody()
  addFace()
  scene.add(human)
  clock = new THREE.Clock()
  resizeObserver = new ResizeObserver(resize)
  resizeObserver.observe(canvas)
  resize()
  animate()
})

onBeforeUnmount(() => {
  if (animationFrame) window.cancelAnimationFrame(animationFrame)
  resizeObserver?.disconnect()
  human?.traverse(object => {
    object.geometry?.dispose?.()
    if (Array.isArray(object.material)) object.material.forEach(item => item.dispose())
    else object.material?.dispose?.()
  })
  renderer?.dispose()
})
</script>

<template>
  <div class="real-digital-human" :class="{ 'is-speaking': speaking, 'motion-active': motionActive }">
    <canvas ref="canvasRef" class="real-digital-human-canvas" aria-label="真人风格数字人"></canvas>
    <span class="real-digital-human-label">{{ motionActive ? '老师动作同步' : 'AI 手势' }}</span>
  </div>
</template>
