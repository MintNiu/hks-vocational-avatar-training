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
let leftSclera
let rightSclera
let mouth
let faceGroup
let leftUpperArm
let leftLowerArm
let rightUpperArm
let rightLowerArm
let leftLeg
let rightLeg
let smoothedPose = []

function material(color, roughness = .62, metalness = .04) {
  return new THREE.MeshStandardMaterial({ color, roughness, metalness })
}

/**
 * Build a small, self-contained procedural human.  The real mode deliberately
 * uses generated geometry rather than a downloaded photograph or a model with
 * unclear provenance, so the demo can be distributed without a portrait
 * licence while still reading as a person at card size.
 */
function detailMesh(geometry, materialInstance, position, scale = [1, 1, 1], rotation = [0, 0, 0]) {
  const mesh = new THREE.Mesh(geometry, materialInstance)
  mesh.position.set(...position)
  mesh.scale.set(...scale)
  mesh.rotation.set(...rotation)
  return mesh
}

function limb(length, radius, color) {
  const group = new THREE.Group()
  const mesh = new THREE.Mesh(new THREE.CylinderGeometry(radius * .9, radius, length, 18), material(color))
  mesh.position.y = -length / 2
  group.add(mesh)
  return group
}

function addFace() {
  const skin = material(0xd99584, .62)
  const skinShadow = material(0xb86e67, .7)
  const hairMaterial = material(0x23283f, .42, .02)
  const hairHighlight = material(0x3b4164, .38, .03)
  const face = new THREE.Group()
  faceGroup = face
  const head = new THREE.Mesh(new THREE.SphereGeometry(.58, 40, 28), skin)
  head.scale.set(.91, 1.1, .84)
  head.position.set(0, 2.08, .02)
  face.add(head)
  // 发帽、后发和两侧发束分开，轮廓比单一半球更接近真人发型。
  const hair = new THREE.Mesh(new THREE.SphereGeometry(.62, 40, 22, 0, Math.PI * 2, 0, Math.PI * .4), hairMaterial)
  hair.scale.set(1, 1.08, .9)
  hair.position.set(0, 2.29, .01)
  face.add(hair)
  const backHair = detailMesh(new THREE.SphereGeometry(.58, 32, 20), hairMaterial, [0, 1.95, -.07], [1.02, 1.15, .57])
  face.add(backHair)
  const fringe = detailMesh(new THREE.SphereGeometry(.34, 24, 16), hairHighlight, [-.16, 2.42, .43], [1.72, .48, .58], [0, 0, -.16])
  const fringeRight = detailMesh(new THREE.SphereGeometry(.22, 20, 14), hairMaterial, [.2, 2.39, .43], [1.35, .44, .52], [0, 0, .14])
  const sideHairLeft = detailMesh(new THREE.SphereGeometry(.2, 20, 14), hairMaterial, [-.49, 2.05, .06], [.66, 1.75, .62], [0, 0, -.12])
  const sideHairRight = detailMesh(new THREE.SphereGeometry(.2, 20, 14), hairMaterial, [.49, 2.03, .06], [.66, 1.75, .62], [0, 0, .12])
  face.add(fringe, fringeRight, sideHairLeft, sideHairRight)
  // 耳朵和内耳阴影让侧脸轮廓不会像无五官的球体。
  face.add(detailMesh(new THREE.SphereGeometry(.105, 18, 14), skin, [-.52, 2.07, .02], [.72, 1, .7]))
  face.add(detailMesh(new THREE.SphereGeometry(.105, 18, 14), skin, [.52, 2.07, .02], [.72, 1, .7]))
  face.add(detailMesh(new THREE.SphereGeometry(.045, 14, 10), skinShadow, [-.56, 2.07, .09], [.7, 1, .55]))
  face.add(detailMesh(new THREE.SphereGeometry(.045, 14, 10), skinShadow, [.56, 2.07, .09], [.7, 1, .55]))
  const eyeWhite = material(0xfff7ef, .56)
  leftSclera = new THREE.Mesh(new THREE.SphereGeometry(.115, 22, 16), eyeWhite)
  rightSclera = leftSclera.clone()
  leftSclera.scale.set(1.15, .72, .65)
  rightSclera.scale.copy(leftSclera.scale)
  leftSclera.position.set(-.22, 2.14, .49)
  rightSclera.position.set(.22, 2.14, .49)
  face.add(leftSclera, rightSclera)
  const eyeMaterial = material(0x13254c, .32, .12)
  eyeLeft = new THREE.Mesh(new THREE.SphereGeometry(.056, 20, 16), eyeMaterial)
  eyeRight = eyeLeft.clone()
  eyeLeft.position.set(-.22, 2.14, .57)
  eyeRight.position.set(.22, 2.14, .57)
  face.add(eyeLeft, eyeRight)
  const eyeGlow = material(0x66efe6, .2, .25)
  const glintLeft = new THREE.Mesh(new THREE.SphereGeometry(.022, 8, 8), eyeGlow)
  const glintRight = glintLeft.clone()
  glintLeft.position.set(-.19, 2.17, .59)
  glintRight.position.set(.25, 2.17, .59)
  face.add(glintLeft, glintRight)
  // 眉毛、鼻梁和嘴唇用很轻的几何层次表达表情，保持材质和模型完全本地生成。
  const browMaterial = material(0x3a2b3c, .74)
  face.add(detailMesh(new THREE.SphereGeometry(.1, 16, 10), browMaterial, [-.22, 2.29, .53], [2.1, .22, .28], [0, 0, -.13]))
  face.add(detailMesh(new THREE.SphereGeometry(.1, 16, 10), browMaterial, [.22, 2.29, .53], [2.1, .22, .28], [0, 0, .13]))
  face.add(detailMesh(new THREE.SphereGeometry(.065, 16, 12), skinShadow, [0, 2.02, .55], [.72, 1.28, .85]))
  mouth = new THREE.Mesh(new THREE.CircleGeometry(.125, 28), material(0x7e3c50, .78))
  mouth.position.set(0, 1.92, .54)
  mouth.scale.y = .16
  face.add(mouth)
  const lipMaterial = material(0xb8636d, .66)
  face.add(detailMesh(new THREE.SphereGeometry(.075, 18, 12), lipMaterial, [0, 1.945, .555], [1.35, .22, .32]))
  face.add(detailMesh(new THREE.SphereGeometry(.072, 18, 12), lipMaterial, [0, 1.89, .555], [1.4, .2, .3]))
  human.add(face)
}

function addBody() {
  const jacketMaterial = material(0x1b4d80, .5, .1)
  const shirtMaterial = material(0x0a1935, .42, .16)
  const trimMaterial = material(0x9ce9e4, .32, .16)
  const skin = material(0xd99584, .62)
  const torso = new THREE.Mesh(new THREE.BoxGeometry(1.25, 1.08, .56), jacketMaterial)
  torso.position.y = .89
  torso.scale.set(1, 1, .95)
  human.add(torso)
  const shirt = new THREE.Mesh(new THREE.ConeGeometry(.29, .76, 4), shirtMaterial)
  shirt.position.set(0, 1.04, .33)
  shirt.rotation.y = Math.PI / 4
  human.add(shirt)
  // 领口和外套翻领增加服装层次，形成可辨认的真人风格上半身。
  const collarLeft = detailMesh(new THREE.BoxGeometry(.22, .4, .035), trimMaterial, [-.15, 1.32, .36], [1, 1, 1], [0, 0, -.43])
  const collarRight = detailMesh(new THREE.BoxGeometry(.22, .4, .035), trimMaterial, [.15, 1.32, .36], [1, 1, 1], [0, 0, .43])
  human.add(collarLeft, collarRight)
  const neck = new THREE.Mesh(new THREE.CylinderGeometry(.2, .23, .3, 18), skin)
  neck.position.y = 1.53
  human.add(neck)
  human.add(detailMesh(new THREE.SphereGeometry(.075, 14, 10), trimMaterial, [0, 1.2, .38], [1.1, .65, .35]))

  leftUpperArm = limb(.56, .14, 0x244f84)
  rightUpperArm = limb(.56, .14, 0x244f84)
  leftLowerArm = limb(.5, .115, 0x326b9d)
  rightLowerArm = limb(.5, .115, 0x326b9d)
  leftUpperArm.position.set(-.68, 1.26, 0)
  rightUpperArm.position.set(.68, 1.26, 0)
  leftLowerArm.position.y = -.56
  rightLowerArm.position.y = -.56
  leftUpperArm.add(leftLowerArm)
  rightUpperArm.add(rightLowerArm)
  // 手掌、袖口独立成层，动作时会跟随前臂而不是停留在肩膀。
  const cuffMaterial = material(0x83d8de, .36, .12)
  leftLowerArm.add(detailMesh(new THREE.CylinderGeometry(.12, .11, .055, 14), cuffMaterial, [0, -.46, 0], [1, 1, 1], [0, 0, 0]))
  rightLowerArm.add(detailMesh(new THREE.CylinderGeometry(.12, .11, .055, 14), cuffMaterial, [0, -.46, 0], [1, 1, 1], [0, 0, 0]))
  leftLowerArm.add(detailMesh(new THREE.SphereGeometry(.14, 18, 14), skin, [0, -.53, 0], [.72, 1.0, .72]))
  rightLowerArm.add(detailMesh(new THREE.SphereGeometry(.14, 18, 14), skin, [0, -.53, 0], [.72, 1.0, .72]))
  human.add(leftUpperArm, rightUpperArm)

  const lowerBody = new THREE.Mesh(new THREE.CylinderGeometry(.48, .58, .45, 20), jacketMaterial)
  lowerBody.position.y = .23
  human.add(lowerBody)
  const belt = new THREE.Mesh(new THREE.BoxGeometry(.94, .1, .58), shirtMaterial)
  belt.position.set(0, .42, .02)
  human.add(belt)
  human.add(detailMesh(new THREE.BoxGeometry(.11, .11, .05), trimMaterial, [0, .42, .31]))
  leftLeg = limb(.7, .18, 0x19345f)
  rightLeg = limb(.7, .18, 0x19345f)
  leftLeg.position.set(-.29, .05, 0)
  rightLeg.position.set(.29, .05, 0)
  leftLeg.rotation.z = -.04
  rightLeg.rotation.z = .04
  const shoeMaterial = material(0x111d35, .34, .22)
  leftLeg.add(detailMesh(new THREE.SphereGeometry(.2, 20, 12), shoeMaterial, [0, -.74, .11], [1.15, .48, 1.65]))
  rightLeg.add(detailMesh(new THREE.SphereGeometry(.2, 20, 12), shoeMaterial, [0, -.74, .11], [1.15, .48, 1.65]))
  human.add(leftLeg, rightLeg)
}

function smoothTeacherPose() {
  const target = props.motionActive && props.pose?.length >= 29 ? props.pose : []
  if (!target.length) {
    smoothedPose = []
    return smoothedPose
  }
  if (smoothedPose.length !== target.length) {
    smoothedPose = target.map(point => ({ ...point }))
    return smoothedPose
  }
  // 60 FPS 渲染中对 20 FPS 姿态结果做短时插值，响应更快且不会抖动。
  const alpha = .38
  target.forEach((point, index) => {
    const current = smoothedPose[index]
    current.x += (point.x - current.x) * alpha
    current.y += (point.y - current.y) * alpha
    current.z += (point.z - current.z) * alpha
    current.visibility += (point.visibility - current.visibility) * alpha
  })
  return smoothedPose
}

function getPoseAngle(start, end, fallback, pose = smoothedPose) {
  const from = pose?.[start]
  const to = pose?.[end]
  if (!from || !to || from.visibility < .38 || to.visibility < .38) return fallback
  // MediaPipe y 轴向下，Three.js 人像 y 轴向上，因此取反。
  return Math.atan2(-(to.y - from.y), (1 - to.x) - (1 - from.x))
}

function applyMotion(elapsed) {
  const talking = props.speaking
  const gesture = talking ? Math.sin(elapsed * 3.2) * .18 : Math.sin(elapsed * 1.25) * .06
  const gait = Math.sin(elapsed * (talking ? 3.8 : 1.6)) * (talking ? .12 : .055)
  // MediaPipe Pose 输出 33 点；只有在躯干、髋、膝和踝同时可用时才进入
  // 全身映射，避免老师短暂出画面时把局部动作误认为完整姿态。
  const pose = smoothTeacherPose()
  if (props.motionActive && pose.length >= 29) {
    leftUpperArm.rotation.z = THREE.MathUtils.clamp(getPoseAngle(11, 13, .55, pose) - .2, -1.2, 1.2)
    leftLowerArm.rotation.z = THREE.MathUtils.clamp(getPoseAngle(13, 15, .35, pose) - .55, -1.4, 1.4)
    rightUpperArm.rotation.z = THREE.MathUtils.clamp(getPoseAngle(12, 14, 2.6, pose) + .2, -1.2, 1.2)
    rightLowerArm.rotation.z = THREE.MathUtils.clamp(getPoseAngle(14, 16, 2.8, pose) - 2.45, -1.4, 1.4)
    leftLeg.rotation.z = THREE.MathUtils.clamp(getPoseAngle(23, 25, -1.62, pose) + 1.62, -.55, .55)
    rightLeg.rotation.z = THREE.MathUtils.clamp(getPoseAngle(24, 26, -1.52, pose) + 1.52, -.55, .55)
    const nose = pose[0]
    const shoulderLeft = pose[11]
    const shoulderRight = pose[12]
    const hipLeft = pose[23]
    const hipRight = pose[24]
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
  if (leftSclera && rightSclera) {
    leftSclera.scale.y = blink ? .1 : .72
    rightSclera.scale.y = blink ? .1 : .72
  }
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
  // 35° vertical视场让头顶到鞋面都落在小尺寸路演卡片内；过窄会把
  // 程序化真人的腿脚裁掉，进而削弱姿态映射的可见反馈。
  camera = new THREE.PerspectiveCamera(35, 1, .1, 20)
  camera.position.set(0, 1.2, 5.6)
  camera.lookAt(0, 1.02, 0)
  human = new THREE.Group()
  // 采用全身取景，让真人模式的双腿也能在小尺寸演示卡片里完整露出。
  human.position.y = .06
  human.scale.setScalar(.76)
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
