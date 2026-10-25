/* Change content here; all times are seconds of video playback. */
export const bannerConfig = {
  media: {
    intro: {src:'/homepage/assets/banner-intro.mp4', poster:'/homepage/assets/banner-poster.jpg', label:'Trailer mở đầu', timeline:'/homepage/assets/banner-intro.timeline.json', effects:'/homepage/assets/banner-intro.effects.json'},
    feature: {src:'/homepage/assets/banner-loop.mp4', label:'Video nền điện ảnh', timeline:'/homepage/assets/banner-loop.timeline.json', effects:'/homepage/assets/banner-loop.effects.json'}
  },
  timing: {introReveal:5.5, titleEntrance:1.5, titleStagger:.18, titleHold:5, finalFrameHold:1, fadeOut:.22, fadeIn:.1},
  titles: [
    ['MỌI CÂU CHUYỆN.', {text:'MỘT THẾ GIỚI ',accent:'MỚI.'}],
    ['CHẠM TỪNG KHUNG HÌNH.', {text:'ĐÁNH THỨC ',accent:'CẢM XÚC.'}],
    ['TẮT ĐI ỒN ÀO.', {text:'BẬT LÊN ',accent:'ĐIỆN ẢNH.'}],
    ['MỘT TẤM VÉ.', {text:'NGÀN ĐIỀU ',accent:'ĐÁNG NHỚ.'}]
  ],
  introTicket: {
    brand:'CINEMA®', edition:'ORIGINAL PASS', eyebrow:'YOUR NEXT MOVIE NIGHT', poster:'/homepage/assets/cinema-movie-time.jpg', posterAlt:'Bắp nước, cuộn phim và bảng hiệu Movie Time Cinema', posterPosition:'50% 50%',
    title:['HẸN NHAU','Ở RẠP.'], tagline:['MỘT TẤM VÉ.','NGÀN ĐIỀU ĐÁNG NHỚ.'], serial:'NO. 000001'
  },
  film: {
    kicker:'KIMETSU NO YAIBA · THE MOVIE', heading:['THANH GƯƠM','DIỆT QUỶ'], subtitle:'VÔ HẠN THÀNH',
    description:['Bước vào thành trì vô tận.','Nơi trận chiến định mệnh bắt đầu.'],
    ticket: {brand:'CINEMA®', series:'MOVIE PASS', poster:'/homepage/assets/infinity-castle.jpg', posterAlt:'Poster Thanh Gươm Diệt Quỷ – Vô Hạn Thành', posterPosition:'50% 45%', eyebrow:'THANH GƯƠM DIỆT QUỶ', title:['VÔ HẠN','THÀNH'], englishTitle:'INFINITY CASTLE', backMessage:['MỘT TRẬN CHIẾN.','VÔ VÀN CẢM XÚC.']}
  },
  ambient: {
    mode:'timeline', // 'timeline' = precomputed colors; 'live' = sample video in browser.
    sampleHz:8, smoothing:.35,
    fallback:{left:[35,69,110],right:[120,48,31],bottom:[91,42,27]},
    cues:{intro:[],feature:[]} // Optional extra bloom cues; scene events live in media.effects JSON.

  }
};
