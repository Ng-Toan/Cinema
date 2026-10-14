"""Linux CI: one disposable SQL Server; bootstrap only, then existing Maven tests."""
import argparse
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import time
from verify_test_reports import check_reports, sanitized_artifacts

IMAGE = 'mcr.microsoft.com/mssql/server@sha256:742481d1b1186cccc81220a1eaacef244ca8d0f7d19c8e5c70df8ae541ffbab2'
ROOT = Path(__file__).resolve().parents[2]

def run(args, **kwargs):
    return subprocess.run(args, check=True, **kwargs)

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--reports', type=Path, required=True)
    args = parser.parse_args()
    reports = args.reports.resolve()
    if reports == ROOT or ROOT in reports.parents:
        raise RuntimeError('Reports must be outside the repository')
    raw = reports / 'raw'
    raw.mkdir(parents=True, exist_ok=True)
    name = os.environ.get('CINEMA_CI_CONTAINER', 'cinema-ci-' + secrets.token_hex(8))
    if not re.fullmatch(r'cinema-ci-[a-z0-9-]+', name):
        raise RuntimeError('Unsafe CI container name')
    env = os.environ.copy()
    credentials = ['Aa1!' + secrets.token_hex(32) for _ in range(3)]
    for value in credentials:
        if os.environ.get('GITHUB_ACTIONS') == 'true':
            print('::add-mask::' + value, flush=True)
    env.update(MSSQL_SA_PASSWORD=credentials[0], CINEMA_DB_USERNAME='cinema_ci_app',
               CINEMA_DB_PASSWORD=credentials[1], CINEMA_FLYWAY_USERNAME='cinema_ci_migration',
               CINEMA_FLYWAY_PASSWORD=credentials[2])
    sqlcmd = ['docker', 'exec', '-i', name, 'bash', '-c',
              'export SQLCMDPASSWORD="$MSSQL_SA_PASSWORD"; exec /opt/mssql-tools18/bin/sqlcmd -S localhost -U sa -C -b -l 3']
    created = False
    try:
        run(['docker', 'pull', IMAGE])
        run(['docker', 'run', '-d', '--name', name, '--memory', '3g', '--cpus', '2',
             '-e', 'ACCEPT_EULA=Y', '-e', 'MSSQL_PID=Express', '-e', 'MSSQL_MEMORY_LIMIT_MB=2048',
             '-e', 'MSSQL_SA_PASSWORD', '-p', '127.0.0.1::1433', IMAGE], env=env)
        created = True
        deadline = time.monotonic() + 180
        while True:
            probe = subprocess.run(sqlcmd, input='SET NOCOUNT ON; SELECT 1;\n', text=True,
                                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=10)
            if probe.returncode == 0:
                break
            if time.monotonic() >= deadline:
                raise RuntimeError('SQL Server did not accept a real query within 180 seconds')
            time.sleep(3)
        binding = run(['docker', 'inspect', '--format', '{{json .NetworkSettings.Ports}}', name],
                      capture_output=True, text=True)
        port = json.loads(binding.stdout)['1433/tcp'][0]['HostPort']
        if not port.isdigit():
            raise RuntimeError('Invalid Docker mapped port')
        env['CINEMA_TEST_JDBC_URL'] = f'jdbc:sqlserver://localhost:{port};databaseName=QuanLiCinemaMappingTest;encrypt=true;trustServerCertificate=true'
        sql = (ROOT / 'database/bootstrap/create-database.sql').read_text(encoding='utf-8')
        replacements = {'Database': 'QuanLiCinemaMappingTest', 'AppLogin': env['CINEMA_DB_USERNAME'],
                        'MigrationLogin': env['CINEMA_FLYWAY_USERNAME'], 'AppPassword': credentials[1],
                        'MigrationPassword': credentials[2]}
        for key, value in replacements.items():
            sql = sql.replace('{{' + key + '}}', value.replace("'", "''"))
        # Only bootstrap SQL is executed here. Flyway alone creates the schema.
        run(sqlcmd, input=sql, text=True, stdout=subprocess.DEVNULL)
        run(['bash', './mvnw', '--batch-mode', '--no-transfer-progress', 'clean', 'verify',
             '-Dcinema.test.reports-directory=' + str(raw)], cwd=ROOT / 'backend', env=env)
        total = check_reports(raw)
        print(f'Verified {total} tests; required context/persistence/schema suites executed', flush=True)
    finally:
        try:
            sanitized_artifacts(raw, reports / 'artifact', credentials)
        finally:
            if created:
                run(['docker', 'rm', '-f', name], stdout=subprocess.DEVNULL)

if __name__ == '__main__':
    main()
