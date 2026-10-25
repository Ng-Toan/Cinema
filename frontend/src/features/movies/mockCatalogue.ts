import type { CatalogueService, Movie, ShowDay, Review } from './catalogueTypes.ts'
const assets = '/homepage/assets/'
// All fixtures stay at the adapter boundary. These are demonstration descriptions.
const seeds = [
  { title: 'Thanh Gươm Diệt Quỷ: Vô Hạn Thành', tagline: 'Bước vào thành trì vô tận.', genres: ['Hoạt hình', 'Hành động'], ageRating: 'T16', durationMinutes: 155, posterUrl: assets + 'infinity-castle.jpg', trailerUrl: assets + 'banner-intro.mp4', description: 'Một hành trình vào thành trì không có điểm kết thúc. Những người đồng đội cùng đối mặt với thử thách quyết định, nơi lòng dũng cảm và tình bạn trở thành ánh sáng giữa bóng tối.' },
  { title: 'Giữa Những Vì Sao', tagline: 'Có những khoảng cách chỉ trái tim vượt qua.', genres: ['Khoa học viễn tưởng', 'Phiêu lưu'], ageRating: 'T13', durationMinutes: 142, posterUrl: assets + 'poster-1.jpg', description: 'Một tín hiệu từ vùng trời xa đưa nhóm thám hiểm trẻ đến hành trình vượt khỏi bản đồ quen thuộc. Khi đường về mờ dần, họ phải tìm lời giải từ những ký ức đã bỏ lại.' },
  { title: 'Miền Cát', tagline: 'Mỗi dấu chân đều kể một câu chuyện.', genres: ['Phiêu lưu', 'Giả tưởng'], ageRating: 'T16', durationMinutes: 128, posterUrl: assets + 'poster-2.jpg', description: 'Giữa miền cát trải dài, một người dẫn đường đưa đoàn lữ hành đến vùng đất mới. Hành trình trở thành cuộc khám phá về niềm tin, sự lựa chọn và mái nhà.' },
  { title: 'Thành Phố Sau Mưa', tagline: 'Một cuộc gặp, một khởi đầu.', genres: ['Tâm lý', 'Lãng mạn'], ageRating: 'T13', durationMinutes: 108, posterUrl: assets + 'poster-3.jpg', description: 'Hai con người gặp lại nhau trong thành phố vừa qua một cơn mưa. Những buổi đi bộ và câu chuyện chưa kể giúp họ nhìn thấy nhịp sống khác giữa những ngày bận rộn.' },
  { title: 'Phía Bên Kia', tagline: 'Điều bí ẩn đang chờ được lắng nghe.', genres: ['Bí ẩn', 'Giật gân'], ageRating: 'T18', durationMinutes: 116, posterUrl: assets + 'poster-4.jpg', description: 'Một cuốn băng cũ dẫn nữ phóng viên về ngôi làng bên rừng. Càng tìm hiểu câu chuyện bị lãng quên, cô càng nhận ra những lời kể có nhiều hơn một mặt.' },
  { title: 'Ngày Mai Rực Rỡ', tagline: 'Những điều nhỏ bé làm nên một ngày lớn.', genres: ['Gia đình', 'Tâm lý'], ageRating: 'P', durationMinutes: 102, posterUrl: assets + 'poster-5.jpg', description: 'Một gia đình dành cuối tuần sửa lại ngôi nhà cũ. Giữa những bất đồng và kỷ niệm, họ tìm thấy cách bắt đầu cuộc trò chuyện đã trì hoãn quá lâu.' },
]
export const demoMovies: Movie[] = [...seeds.map((seed, index) => ({ ...seed, id: String(9007199254740993n + BigInt(index)), status: 'now' as const, language: 'Phụ đề tiếng Việt', releaseDate: '2026-10-16' })), ...seeds.slice(1, 4).map((seed, index) => ({ ...seed, id: String(9007199254741000n + BigInt(index)), title: ['Chuyến Đi Cuối Mùa', 'Bên Kia Bình Minh', 'Hẹn Lại Ngày Nắng'][index], status: 'soon' as const, language: 'Phụ đề tiếng Việt', releaseDate: '2026-11-20' }))]
export class CatalogueError extends Error {
  readonly code: string
  constructor(message: string, code = 'UNAVAILABLE') { super(message); this.code = code }
}
export type MockSettings = { scenario: string; count: number; delay: number }
function dateAt(offset: number) { return new Date(Date.now() + offset * 86400000).toLocaleDateString('en-CA', { timeZone: 'Asia/Ho_Chi_Minh' }) }
function scheduleFor(movie: Movie): ShowDay[] {
  return Array.from({ length: 7 }, (_, index) => {
    const date = dateAt(index)
    const state = movie.status === 'soon' || index === 3 ? 'UNRELEASED' : index === 4 ? 'NO_SHOWS' : 'OPEN'
    return { date, state, showtimes: state === 'OPEN' ? ['17:30', '20:00', '22:15'].map((time, slot) => {
      const startAt = new Date(`${date}T${time}:00+07:00`).toISOString()
      const salesCloseAt = new Date(Date.parse(startAt) - 15 * 60000).toISOString()
      return { id: `${movie.id}${index}${slot}`, movieId: movie.id, room: slot === 1 ? 'Phòng 2' : 'Phòng 1', startAt, salesCloseAt, format: '2D · Phụ đề', status: index === 2 ? 'SOLD_OUT' : Date.parse(salesCloseAt) <= Date.now() ? 'SALES_CLOSED' : 'AVAILABLE' }
    }) : [] } as ShowDay
  })
}
export function createMockCatalogue(settings: MockSettings): CatalogueService {
  async function wait(signal?: AbortSignal) {
    await new Promise<void>((resolve, reject) => {
      if (signal?.aborted) { reject(new DOMException('Aborted', 'AbortError')); return }
      const abort = () => { clearTimeout(timer); reject(new DOMException('Aborted', 'AbortError')) }
      const timer = setTimeout(() => { signal?.removeEventListener('abort', abort); resolve() }, settings.delay)
      signal?.addEventListener('abort', abort, { once: true })
    })
    if (settings.scenario === 'error') throw new CatalogueError('Không tải được dữ liệu. Vui lòng thử lại.')
  }
  function find(id: string) { const movie = demoMovies.find(movie => movie.id === id); if (!movie) throw new CatalogueError('Phim không tồn tại hoặc đã ngừng công bố.', 'NOT_FOUND'); return movie }
  return {
    async list(status, signal) { await wait(signal); return settings.scenario === 'empty' ? [] : demoMovies.filter(movie => movie.status === status).slice(0, settings.count) },
    async detail(id, signal) { await wait(signal); return find(id) },
    async schedule(id, signal) { await wait(signal); return settings.scenario === 'no-shows' ? [] : scheduleFor(find(id)) },
    async reviews(id, page, signal) {
      await wait(signal); find(id)
      const all: Review[] = settings.scenario === 'empty' ? [] : [
        { id: id + '-r1', author: 'Khán giả An', rating: 5, text: 'Hình ảnh ấn tượng và nhịp kể cuốn hút. Một buổi tối đáng nhớ tại rạp.', createdAt: '2026-10-22' },
        { id: id + '-r2', author: 'Khán giả Minh', rating: 4, text: 'Mình thích âm thanh và những khoảnh khắc lắng lại của câu chuyện.', createdAt: '2026-10-21' },
        { id: id + '-r3', author: 'Khán giả Linh', rating: 4, text: 'Một lựa chọn thú vị để xem cùng bạn bè.', createdAt: '2026-10-20' },
      ]
      return { items: all.slice((page - 1) * 2, page * 2), average: all.length ? 4.3 : 0, total: all.length, page, pages: Math.max(1, Math.ceil(all.length / 2)) }
    },
  }
}
