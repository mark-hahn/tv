<template>
  <div
    v-if="dlg"
    id="app-dialog"
    @click.stop="close(false)"
    style="
      position: fixed;
      font-size: 18px;
      top: 0;
      left: 0;
      width: 100%;
      height: 100%;
      background: rgba(0, 0, 0, 0.5);
      display: flex;
      justify-content: center;
      align-items: center;
      z-index: 20000;
    "
  >
    <div
      @click.stop
      style="
        background: white;
        padding: 30px;
        border-radius: 10px;
        max-width: 620px;
        box-shadow: 0 4px 20px rgba(0, 0, 0, 0.3);
      "
    >
      <div
        style="
          font-size: 18px;
          margin-bottom: 20px;
          line-height: 1.5;
          white-space: pre-line;
          overflow-wrap: anywhere;
          max-height: 70vh;
          overflow-y: auto;
        "
      >
        {{ dlg.msg }}
      </div>
      <div style="display: flex; gap: 10px; justify-content: flex-end">
        <button
          v-if="dlg.cancelLabel"
          @click.stop="close(false)"
          style="
            padding: 8px 20px;
            font-size: 18px;
            cursor: pointer;
            border-radius: 5px;
            border: 1px solid #ccc;
            background: white;
          "
        >
          {{ dlg.cancelLabel }}
        </button>
        <button
          @click.stop="close(true)"
          style="
            padding: 8px 20px;
            font-size: 18px;
            cursor: pointer;
            border-radius: 5px;
            border: 1px solid #ccc;
            background: white;
          "
        >
          {{ dlg.okLabel }}
        </button>
      </div>
    </div>
  </div>
</template>

<script>
import { dialogQueue, closeDialog } from "../dialog.js";

export default {
  name: "AppDialog",
  computed: {
    dlg() {
      return dialogQueue[0] || null;
    },
  },
  mounted() {
    window.addEventListener("keydown", this.onKey, true);
  },
  beforeUnmount() {
    window.removeEventListener("keydown", this.onKey, true);
  },
  methods: {
    close(ok) {
      closeDialog(ok);
    },
    // Like the browser's dialog, it takes every key while open: Enter is OK,
    // Escape is Cancel, the rest never reach the panes.
    onKey(e) {
      if (!this.dlg) return;
      e.preventDefault();
      e.stopPropagation();
      if (e.repeat) return;
      if (e.key === "Enter") this.close(true);
      else if (e.key === "Escape") this.close(false);
    },
  },
};
</script>
