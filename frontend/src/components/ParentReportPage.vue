<script setup>
import ChildLearningWorkbench from './ChildLearningWorkbench.vue'

const emit = defineEmits(['back-to-practice'])
</script>

<template>
  <div class="teacher-page learning-page parent-report-page roadshow-page">
    <header class="teacher-topbar">
      <div>
        <div class="breadcrumb">家长中心 <span>/</span> 成长报告</div>
        <h1>家长查看报告</h1>
      </div>
      <div class="top-actions">
        <span class="status-pill"><b></b>报告演示</span>
        <button class="outline-button" @click="emit('back-to-practice')">返回数字人互动</button>
      </div>
    </header>
    <section class="teacher-content">
      <p class="page-intro">选择班级和幼儿，查看聊天摘要、参与记录及教师可分享的成长报告。</p>
      <ChildLearningWorkbench focus="report" />
    </section>
  </div>
</template>
