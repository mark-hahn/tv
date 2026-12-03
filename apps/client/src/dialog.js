// The app's alert and confirm, in place of the browser's tiny-font ones.
// AppDialog.vue (mounted once in App.vue) shows the first queued dialog in the
// same style as the panes' own modals; a second one waits its turn.
import { reactive } from "vue";

export const dialogQueue = reactive([]);

function open(msg, okLabel, cancelLabel) {
  return new Promise((resolve) => {
    dialogQueue.push({ msg: String(msg ?? ""), okLabel, cancelLabel, resolve });
  });
}

// Resolves true for OK (or Enter), false for Cancel, Escape or a click outside.
export const confirmDialog = (msg, okLabel = "OK") =>
  open(msg, okLabel, "Cancel");

// Resolves when it is closed.
export const alertDialog = (msg) => open(msg, "OK", null);

export function closeDialog(ok) {
  dialogQueue.shift()?.resolve(ok);
}
