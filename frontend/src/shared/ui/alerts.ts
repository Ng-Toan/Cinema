import Swal, { type SweetAlertOptions } from 'sweetalert2'
import 'sweetalert2/dist/sweetalert2.min.css'
import './alerts.css'

export function fireAlert(options: SweetAlertOptions) {
  return Swal.fire({
    target: document.querySelector<HTMLElement>('dialog[open]:modal') ||
      document.querySelector<HTMLElement>('.cinema-admin') || document.body,
    confirmButtonColor: '#218653',
    cancelButtonColor: '#747b85',
    denyButtonColor: '#bd5353',
    confirmButtonText: 'Đã hiểu',
    cancelButtonText: 'Hủy',
    keydownListenerCapture: true,
    stopKeydownPropagation: true,
    customClass: { container: 'cinema-alert-container', popup: 'cinema-alert', confirmButton: 'cinema-confirm' },
    returnFocus: true,
    // Remove the keyboard handler before a containing dialog can unmount.
    animation: false,
    ...options,
  })
}

export function closeDialogAlerts(dialog: HTMLDialogElement) {
  if (Swal.getContainer()?.closest('dialog') === dialog) Swal.close()
}

export async function confirmAction(title: string, text: string, confirmButtonText = 'Xác nhận') {
  const result = await fireAlert({
    icon: 'warning',
    titleText: title,
    text,
    showCancelButton: true,
    confirmButtonText,
    focusCancel: true,
  })
  return result.isConfirmed
}
