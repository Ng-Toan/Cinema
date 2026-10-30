"""Require executed integration suites and create artifacts without environment/log dumps."""
from pathlib import Path
import argparse
import xml.etree.ElementTree as ET

REQUIRED = {'com.ngtoan.cinema.CinemaApplicationTests',
            'com.ngtoan.cinema.PersistenceMappingTests', 'com.ngtoan.cinema.SchemaContractTests',
            'com.ngtoan.cinema.RegistrationIntegrationTests', 'com.ngtoan.cinema.RegistrationSecurityTests',
            'com.ngtoan.cinema.RegistrationValidationTests', 'com.ngtoan.cinema.BrevoRegistrationEmailTests',
            'com.ngtoan.cinema.AuthenticationIntegrationTests', 'com.ngtoan.cinema.AuthenticationSecurityTests',
            'com.ngtoan.cinema.LoginLimiterTests',
            'com.ngtoan.cinema.GoogleAccountIntegrationTests', 'com.ngtoan.cinema.GoogleFlowTests',
            'com.ngtoan.cinema.GoogleOidcProtocolTests',
            'com.ngtoan.cinema.AccountProfileSecurityTests', 'com.ngtoan.cinema.AccountBrowserIntegrationTests',
            'com.ngtoan.cinema.GooglePasswordGrantTests', 'com.ngtoan.cinema.GoogleCallbackDiagnosticsTests'}

def check_reports(directory):
    suites = [ET.parse(path).getroot() for path in Path(directory).glob('TEST-*.xml')]
    total = sum(int(suite.get('tests', '0')) for suite in suites)
    executed = {suite.get('name') for suite in suites if int(suite.get('tests', '0')) > 0}
    if total <= 0 or not REQUIRED <= executed:
        raise RuntimeError('No executed tests or missing required integration suites')
    if any(int(suite.get(key, '0')) for suite in suites for key in ('failures', 'errors', 'skipped')):
        raise RuntimeError('Test failure/error/skipped detected')
    return total

def sanitized_artifacts(raw, output, credentials):
    output = Path(output)
    output.mkdir(parents=True, exist_ok=True)
    count = 0
    incomplete = 0
    for path in Path(raw).glob('TEST-*.xml'):
        try:
            root = ET.parse(path).getroot()
        except (ET.ParseError, OSError):
            incomplete += 1
            continue
        for parent in root.iter():
            for child in list(parent):
                if child.tag in ('properties', 'system-out', 'system-err'):
                    parent.remove(child)
        text = ET.tostring(root, encoding='unicode')
        for credential in credentials:
            text = text.replace(credential, '[REDACTED]')
        (output / path.name).write_text(text, encoding='utf-8')
        count += 1
    (output / 'summary.txt').write_text(f'Collected {count} sanitized test suite XML files; {incomplete} incomplete/unreadable files. Job status is authoritative.\n', encoding='utf-8')

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('directory')
    args = parser.parse_args()
    print(f'Verified {check_reports(args.directory)} tests and all required integration suites')
