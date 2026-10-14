import { mkdtempSync, rmdirSync, symlinkSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'
import { parseArgs } from 'node:util'

const projectRoot = fileURLToPath(new URL('../', import.meta.url))
const mode = process.argv[2]
const { values } = parseArgs({
  args: process.argv.slice(3),
  options: {
    host: { type: 'string' },
    port: { type: 'string' },
    strictPort: { type: 'boolean' },
    open: { type: 'boolean' },
  },
})

// Vite treats '#' in filesystem paths as a URL fragment. A temporary junction
// lets it use the same project files without renaming or copying the repository.
let temporaryDirectory
let root = projectRoot
if (process.platform === 'win32' && projectRoot.includes('#')) {
  temporaryDirectory = mkdtempSync(join(tmpdir(), 'cinema-vite-'))
  root = join(temporaryDirectory, 'project')
  symlinkSync(projectRoot, root, 'junction')
}

function cleanup() {
  if (temporaryDirectory) {
    // Remove only the junction and its empty parent; never recurse into source.
    rmdirSync(root)
    rmdirSync(temporaryDirectory)
    temporaryDirectory = undefined
  }
}
process.on('exit', cleanup)

// Import Vite through the junction too, so its internal client uses a safe path.
const { build, createServer, preview } = await import(
  pathToFileURL(join(root, 'node_modules/vite/dist/node/index.js')).href
)

const network = {
  host: values.host,
  port: values.port === undefined ? undefined : Number(values.port),
  strictPort: values.strictPort,
  open: values.open,
}
const config = {
  root,
  configFile: join(root, 'vite.config.ts'),
  server: network,
  preview: network,
}

try {
  if (mode === 'build') {
    await build(config)
  } else if (mode === 'dev' || mode === 'preview') {
    const server = mode === 'dev' ? await createServer(config) : await preview(config)
    if (mode === 'dev') await server.listen()
    server.printUrls()
    let stopping = false
    const stop = async () => {
      if (stopping) return
      stopping = true
      if (mode === 'dev') await server.close()
      else await new Promise((resolve) => server.httpServer.close(resolve))
      process.exit(0)
    }
    process.on('SIGINT', stop)
    process.on('SIGTERM', stop)
  } else {
    throw new Error(`Unsupported Vite command: ${mode}`)
  }
} catch (error) {
  console.error(error)
  process.exitCode = 1
}
