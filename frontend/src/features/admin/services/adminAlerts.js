import {fireAlert} from '../../../shared/ui/alerts';
export {closeDialogAlerts,confirmAction} from '../../../shared/ui/alerts';

export const infoAlert=text=>fireAlert({icon:'info',title:'Thông tin',text});
export const errorAlert=error=>fireAlert({icon:'error',title:'Không thể thực hiện',text:error instanceof Error?error.message:String(error||'Đã xảy ra lỗi. Vui lòng thử lại.'),confirmButtonText:'Đã hiểu'});
export async function confirmSave(draft=false){
 const result=await fireAlert({title:draft?'Bạn có muốn lưu bản nháp?':'Bạn có muốn lưu thay đổi?',text:'Thay đổi chỉ áp dụng trong bản thử hiện tại.',showDenyButton:true,showCancelButton:true,confirmButtonText:draft?'Lưu bản nháp':'Lưu',denyButtonText:'Không lưu',cancelButtonText:'Hủy',focusCancel:true});
 return result.isConfirmed?'saved':result.isDenied?'discarded':'cancelled';
}
export async function finishSave(result,onClose){
 if(result==='cancelled')return;
 onClose();
 // Let React remove the native dialog before placing the result on the body.
 await new Promise(resolve=>setTimeout(resolve,0));
 if(result==='saved')await fireAlert({toast:true,position:'top-end',icon:'success',title:'Đã lưu thành công',showConfirmButton:false,timer:1500,timerProgressBar:true});
 else await fireAlert({icon:'info',title:'Thay đổi chưa được lưu',text:'Dữ liệu trước đó được giữ nguyên.'});
}
export async function confirmDelete(name){
 const result=await fireAlert({icon:'warning',title:'Bạn chắc chắn muốn xóa?',text:`“${name}” sẽ bị xóa khỏi bản thử hiện tại. Bạn có thể tải lại trình duyệt để khôi phục dữ liệu mẫu.`,showCancelButton:true,confirmButtonText:'Có, xóa',cancelButtonText:'Hủy',cancelButtonColor:'#d33',focusCancel:true});
 return result.isConfirmed;
}
export const deletedAlert=()=>fireAlert({icon:'success',title:'Đã xóa!',text:'Dữ liệu đã được xóa khỏi bản thử.',confirmButtonText:'Đóng'});
export function invalidFormMessage(form){
 const field=[...form.elements].find(el=>el.willValidate&&!el.validity.valid);
 if(!field)return '';
 const title=field.closest('label')?.firstChild?.textContent?.replace('*','').trim()||'Thông tin';
 if(field.validity.valueMissing)return `Vui lòng nhập ${title.toLocaleLowerCase('vi')}.`;
 if(field.validity.rangeUnderflow)return `${title} phải lớn hơn hoặc bằng ${field.min}.`;
 return `${title} chưa hợp lệ. Vui lòng kiểm tra lại.`;
}
