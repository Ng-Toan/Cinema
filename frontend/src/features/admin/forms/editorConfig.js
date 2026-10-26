export const CONFIG={
 movies:{title:'phim',fields:[['title','Tên phim','text',true],['durationMinutes','Thời lượng (phút)','number',true],['ageRating','Phân loại tuổi','select',true,['P','K','T13','T16','T18']],['status','Trạng thái','select',true,['DRAFT','PUBLISHED','INACTIVE']],['posterUrl','Đường dẫn poster','text'],['genreIds','Thể loại','genres'],['description','Mô tả','textarea']],initial:{title:'',durationMinutes:120,ageRating:'P',status:'DRAFT',posterUrl:'',description:'',genreIds:[]}},
 genres:{title:'thể loại',fields:[['name','Tên thể loại','text',true]],initial:{name:''}},
 foods:{title:'sản phẩm',fields:[['name','Tên sản phẩm','text',true],['currentPrice','Giá hiện tại (VND)','number',true],['status','Trạng thái','select',true,['AVAILABLE','INACTIVE']],['imageUrl','Đường dẫn hình ảnh','text'],['description','Mô tả','textarea']],initial:{name:'',currentPrice:0,status:'AVAILABLE',description:'',imageUrl:''}},
 rooms:{title:'phòng chiếu',fields:[['name','Tên phòng','text',true],['status','Trạng thái','select',true,['ACTIVE','INACTIVE']]],initial:{name:'',status:'ACTIVE'}},
 seatTypes:{title:'loại ghế',fields:[['name','Tên loại ghế','text',true]],initial:{name:''}},
 news:{title:'bài viết',fields:[['title','Tiêu đề','text',true],['status','Trạng thái','select',true,['DRAFT','PUBLISHED','HIDDEN']],['imageUrl','Đường dẫn ảnh','text'],['content','Nội dung bài viết','textarea',true]],initial:{title:'',status:'DRAFT',imageUrl:'',content:''}},
 accounts:{title:'tài khoản',fields:[['fullName','Họ và tên','text',true],['phone','Số điện thoại','tel'],['dateOfBirth','Ngày sinh','date'],['status','Trạng thái','select',true,['ACTIVE','LOCKED','PENDING_VERIFICATION']]],initial:{}},
 reviews:{title:'kiểm duyệt đánh giá',fields:[['status','Hiển thị','select',true,['VISIBLE','HIDDEN']],['moderationReason','Lý do kiểm duyệt','textarea']],initial:{}},
 seats:{title:'ghế',fields:[['seatCode','Mã ghế','text',true],['rowLabel','Hàng','text',true],['seatNumber','Số ghế','number',true],['seatTypeId','Loại ghế','seatTypes',true],['status','Trạng thái','select',true,['ACTIVE','INACTIVE']]],initial:{seatCode:'',rowLabel:'',seatNumber:1,seatTypeId:'1',status:'ACTIVE'}}
};
