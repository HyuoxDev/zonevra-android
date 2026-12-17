// Crea la llave para firmar la app de Android (una sola vez). No necesita Java ni Android Studio.
//   npm run llave
// Deja en la carpeta "llave/": el archivo .p12, la contraseña y lo que hay que copiar a GitHub y Vercel.
// GUARDA ESA CARPETA EN UN LUGAR SEGURO: sin esta llave no podrás publicar actualizaciones de la misma app.
import forge from 'node-forge';
import { existsSync, mkdirSync, writeFileSync } from 'node:fs';
import { randomBytes, createHash } from 'node:crypto';
import { join } from 'node:path';

const dir = join(process.cwd(), 'llave');
const p12File = join(dir, 'zonevra-release.p12');
if (existsSync(p12File)) {
  console.log('Ya existe una llave en llave/zonevra-release.p12. No se crea otra (perderías la anterior).');
  process.exit(1);
}
mkdirSync(dir, { recursive: true });
console.log('Creando la llave (puede tardar unos segundos)…');
const password = randomBytes(18).toString('base64url');
const keys = forge.pki.rsa.generateKeyPair({ bits: 2048, e: 0x10001 });
const cert = forge.pki.createCertificate();
cert.publicKey = keys.publicKey;
cert.serialNumber = '01' + randomBytes(8).toString('hex');
cert.validity.notBefore = new Date();
cert.validity.notAfter = new Date();
cert.validity.notAfter.setFullYear(cert.validity.notBefore.getFullYear() + 30);
const attrs = [{ name: 'commonName', value: 'Zonevra' }, { name: 'organizationName', value: 'Hyuox' }];
cert.setSubject(attrs);
cert.setIssuer(attrs);
cert.sign(keys.privateKey, forge.md.sha256.create());
const asn1 = forge.pkcs12.toPkcs12Asn1(keys.privateKey, [cert], password, { friendlyName: 'zonevra', algorithm: '3des' });
const der = Buffer.from(forge.asn1.toDer(asn1).getBytes(), 'binary');
writeFileSync(p12File, der);

const certDer = Buffer.from(forge.asn1.toDer(forge.pki.certificateToAsn1(cert)).getBytes(), 'binary');
const sha256 = createHash('sha256').update(certDer).digest('hex').toUpperCase().match(/../g).join(':');
writeFileSync(join(dir, 'ANDROID_KEYSTORE_BASE64.txt'), der.toString('base64'));
writeFileSync(join(dir, 'LEEME.txt'), [
  'Llave de firma de Zonevra para Android',
  '',
  'GUARDA ESTA CARPETA EN UN LUGAR SEGURO (por ejemplo, Google Drive privado o una memoria USB).',
  'No la subas a GitHub ni la compartas. Sin ella no podrás publicar actualizaciones de la app.',
  '',
  'En GitHub → repo zonevra-android → Settings → Secrets and variables → Actions → New repository secret:',
  '  ANDROID_KEYSTORE_BASE64   = todo el contenido de ANDROID_KEYSTORE_BASE64.txt',
  `  ANDROID_KEYSTORE_PASSWORD = ${password}`,
  '',
  'En Vercel (proyecto de la web) → Settings → Environment Variables:',
  `  ANDROID_CERT_SHA256 = ${sha256}`,
  '  (sirve para que los enlaces de zonevra.com se abran directo en la app)',
  '',
].join('\n'));
console.log('\nListo. Abre la carpeta "llave" y sigue LEEME.txt.');
console.log('IMPORTANTE: guarda esa carpeta en un lugar seguro y nunca la subas a GitHub.');
