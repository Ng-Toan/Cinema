import { useState, type ComponentProps } from 'react'
export function MoviePoster({ src, alt, ...props }: ComponentProps<'img'>) {
  const [failed, setFailed] = useState<string>()
  if (!src || failed === src) return <span role="img" aria-label={alt || 'Chưa có ảnh'} style={{ display:'flex', alignItems:'center', justifyContent:'center', width:'100%', height:'100%', minHeight:120, aspectRatio:'2 / 3', background:'#e7e3da', color:'#666', fontSize:14 }}>Chưa có ảnh</span>
  return <img {...props} src={src} alt={alt} onError={() => setFailed(src)} />
}
