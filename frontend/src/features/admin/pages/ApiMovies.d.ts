import type { ImgHTMLAttributes, ReactNode } from 'react'
export function MovieImage(props: { url: string | null; fallback?: ReactNode } & Omit<ImgHTMLAttributes<HTMLImageElement>, 'src' | 'alt'>): ReactNode
export default function ApiMovies(): ReactNode
