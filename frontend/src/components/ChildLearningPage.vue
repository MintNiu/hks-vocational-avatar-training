<script setup>
import ChildLearningWorkbench from './ChildLearningWorkbench.vue'

const emit = defineEmits(['back-to-practice'])
</script>

<template>
  <div class="teacher-page learning-page roadshow-page">
    <header class="teacher-topbar">
      <div>
        <div class="breadcrumb">幼教中心 <span>/</span> 幼儿教学管理</div>
        <h1>幼儿教学管理</h1>
      </div>
      <div class="top-actions">
        <span class="status-pill"><b></b>演示数据同步</span>
        <button class="outline-button" @click="emit('back-to-practice')">返回数字人互动</button>
      </div>
    </header>
    <section class="teacher-content">
      <p class="page-intro">管理班级和幼儿档案，选中幼儿后可回看聊天记录与成长报告。</p>
      <ChildLearningWorkbench />
    </section>
  </div>
</template>
