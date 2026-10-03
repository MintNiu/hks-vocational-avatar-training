import test from 'node:test'
import assert from 'node:assert/strict'

import {
  claspTarget,
  distance3,
  getPosePoint,
  screenPoint,
  solveTwoBone
} from '../src/motion/poseRetargeting.js'

const close = (actual, expected, tolerance = 1e-5) => {
  assert.ok(Math.abs(actual - expected) <= tolerance, `${actual} is not within ${tolerance} of ${expected}`)
}

test('screenPoint mirrors the camera x axis once and preserves depth', () => {
  const leftInCamera = screenPoint({ x: 0.2, y: 0.5, z: -0.3, visibility: 0.9 })
  const rightInCamera = screenPoint({ x: 0.8, y: 0.5, z: -0.3, visibility: 0.9 })

  assert.ok(leftInCamera.x > 0)
  assert.ok(rightInCamera.x < 0)
  close(leftInCamera.x, 0.3)
  close(rightInCamera.x, -0.3)
  close(leftInCamera.z, 0.3)
  close(rightInCamera.z, 0.3)
})

test('getPosePoint rejects missing or low-confidence landmarks safely', () => {
  const pose = []
  pose[11] = { x: 0.2, y: 0.4, z: 0, visibility: 0.8 }
  pose[12] = { x: 0.8, y: 0.4, z: 0, visibility: 0.1 }

  assert.deepEqual(getPosePoint(pose, 11), {
    x: 0.3,
    y: (0.5 - 0.4) / (16 / 9),
    z: -0,
    visibility: 0.8
  })
  assert.equal(getPosePoint(pose, 12), null)
  assert.equal(getPosePoint(undefined, 11), null)
})

test('solveTwoBone reaches a reachable wrist and keeps both segment lengths', () => {
  const start = { x: 0, y: 0, z: 0 }
  const target = { x: 0.6, y: 0.2, z: 0.1 }
  const upperLength = 0.7
  const lowerLength = 0.55
  const result = solveTwoBone(start, target, upperLength, lowerLength, { x: 0, y: 0, z: 1 })

  assert.ok(result)
  close(distance3(start, result.elbow), upperLength)
  close(distance3(result.elbow, result.wrist), lowerLength)
  close(distance3(start, result.wrist), distance3(start, target))
  for (const direction of [result.upperDirection, result.lowerDirection]) {
    assert.ok(Number.isFinite(direction.x))
    assert.ok(Number.isFinite(direction.y))
    assert.ok(Number.isFinite(direction.z))
  }
})

test('claspTarget produces one shared chest target for both wrists', () => {
  const center = { x: 0, y: 0, z: 0 }
  const leftWrist = { x: -0.08, y: -0.08, z: 0.12 }
  const rightWrist = { x: 0.08, y: -0.08, z: 0.1 }
  const target = claspTarget(leftWrist, rightWrist, center, 0.8)

  assert.ok(target)
  assert.ok(target.blend > 0.08)
  close(target.point.x, 0)
  close(target.point.y, -0.08)
  close(target.point.z, 0.052)
  // Both sides consume the same midpoint target, so their final wrist goals
  // cannot drift apart while the clasp blend is active.
  assert.equal(target.point.x, (leftWrist.x + rightWrist.x) / 2)
  assert.equal(target.point.y, (leftWrist.y + rightWrist.y) / 2)
})

test('claspTarget returns null when a wrist is missing', () => {
  assert.equal(claspTarget(null, { x: 0, y: 0, z: 0 }, { x: 0, y: 0, z: 0 }, 1), null)
  assert.equal(claspTarget({ x: 0, y: 0, z: 0 }, null, { x: 0, y: 0, z: 0 }, 1), null)
})
