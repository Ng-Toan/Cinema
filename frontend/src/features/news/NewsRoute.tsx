import { realAuth } from '../auth/realSession'
import { catalogueSource } from '../movies/catalogueSource'
import { NewsPage as DemoNews } from '../customer/AccountContentPages'
import NewsPage from './NewsPage'
// Keep explicit demo mode separate; a failed API request never falls back to it.
export default function NewsRoute() { return realAuth || catalogueSource === 'api' ? <NewsPage /> : <DemoNews /> }
