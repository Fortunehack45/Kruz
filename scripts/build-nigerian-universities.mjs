import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(__dirname, '..');

function cleanWiki(s) {
  return String(s || '')
    .replace(/<ref[^>]*>[\s\S]*?<\/ref>/gi, '')
    .replace(/<ref[^>]*\/>/gi, '')
    .replace(/\[\[([^|\]]+)\|([^\]]+)\]\]/g, '$2')
    .replace(/\[\[([^\]]+)\]\]/g, '$1')
    .replace(/\{\{[^}]+\}\}/g, '')
    .replace(/''+/g, '')
    .replace(/&amp;/g, '&')
    .replace(/&nbsp;/g, ' ')
    .replace(/\.+$/g, '')
    .replace(/\s+/g, ' ')
    .trim();
}

function deriveCode(name, rawCode) {
  const cleaned = cleanWiki(rawCode).replace(/[^A-Za-z0-9-]/g, '').toUpperCase();
  if (cleaned && cleaned.length >= 2 && cleaned.length <= 12) return cleaned;
  const words = name
    .replace(/\(.*?\)/g, '')
    .split(/\s+/)
    .filter((w) => w && !['of', 'and', 'for', 'the', 'in', 'at', 'university', 'state'].includes(w.toLowerCase()));
  if (words.length >= 2) {
    return words.map((w) => w[0]).join('').toUpperCase().slice(0, 8);
  }
  const first = (name.match(/[A-Za-z]+/) || ['UNI'])[0].toUpperCase();
  return first.slice(0, 7);
}

function normalizeName(name) {
  const n = String(name || '')
    .toLowerCase()
    .replace(/\(.*?\)/g, ' ')
    .replace(/defense/g, 'defence')
    .replace(/\bayande\b/g, 'alayande')
    .replace(/nigerian(?=\s+(army|maritime|air\s*force|airforce|police|defence))/g, 'nigeria')
    .replace(/air force/g, 'airforce')
    .replace(/[^a-z0-9]/g, '')
    .replace(/federaluniversityof/g, 'fu')
    .replace(/federaluniversity/g, 'fu')
    .replace(/stateuniversity/g, 'su')
    .replace(/internationaluniversity/g, 'u')
    .replace(/universityof/g, 'u')
    .replace(/universityon/g, 'u')
    .replace(/university/g, 'u');

  // Alias canonical name changes & spelling variants ONLY
  if (n.includes('saaduzungur') || n.includes('bauchisu')) return 'saaduzungursu';
  if (n.includes('airforceinstituteoftechnology') || n.includes('nigeriaairforceu')) return 'afitkaduna';
  if (n.includes('nigeriauoftransportation') || n.includes('fuoftransportation')) return 'futdaura';
  if (n.includes('nigeriamaritimeu')) return 'nigeriamaritimeu';
  if (n.includes('nigeriapoliceacademy')) return 'nigeriapoliceacademy';
  if (n.includes('admiraltyu')) return 'admiraltyu';
  if (n.includes('alexekwueme')) return 'aefunai';
  if (n.includes('abubakar') && n.includes('prince')) return 'paau';
  if (n.includes('yusufmaitamasule') && n.includes('education')) return 'fuekano';
  if (n.includes('yusufmaitamasule')) return 'yumsuk';
  if (n.includes('taisolarin')) return 'tasued';
  if (n.includes('chukwuemekaodumegwuojukwu')) return 'coou';
  if (n.includes('josephsarwuantarka')) return 'jostum';
  if (n.includes('alikodangote')) return 'adustech';
  if (n.includes('olusegunagagu')) return 'oaustech';
  if (n.includes('emmanuelalayande')) return 'eaued';
  if (n.includes('abiolaajimobi')) return 'techu';
  if (n.includes('crossriverstate') || n.includes('crossriveru')) return 'unicross';
  if (n.includes('mewar')) return 'mewar';
  if (n.includes('bayerou')) return 'buk';
  if (n.includes('alansaru')) return 'alansar';
  if (n.includes('dominicanu')) return 'dui';
  if (n.includes('legacyu')) return 'legacy';
  if (n.includes('noku')) return 'nok';
  if (n.includes('redeemersu')) return 'run';
  if (n.includes('skylineu')) return 'sun';
  if (n.includes('uofmkar')) return 'unimkar';
  if (n.includes('veritasu')) return 'vuna';
  if (n.includes('edosuuzairue')) return 'edsu';
  if (n.includes('fupetroleumresources')) return 'fupre';
  if (n.includes('evangelu')) return 'evangel';
  if (n.includes('jameshopeu')) return 'jameshope';
  return n;
}

function normalizeCategory(funding, section) {
  const f = (funding || '').toLowerCase();
  const sec = (section || '').toLowerCase();
  if (f.includes('private') || sec.includes('private')) return 'Private';
  if (f.includes('state') || sec.includes('state')) return 'State';
  return 'Federal';
}

const PINNED_FLAGSHIPS = [
  { code: 'ALL', fullName: 'All Nigerian Campuses', city: 'Nationwide', category: 'All' },
  { code: 'UNILAG', fullName: 'University of Lagos', city: 'Akoka, Lagos', category: 'Federal' },
  { code: 'OAU', fullName: 'Obafemi Awolowo University', city: 'Ile-Ife, Osun', category: 'Federal' },
  { code: 'UI', fullName: 'University of Ibadan', city: 'Ibadan, Oyo', category: 'Federal' },
  { code: 'ABU', fullName: 'Ahmadu Bello University', city: 'Zaria, Kaduna', category: 'Federal' },
  { code: 'LASU', fullName: 'Lagos State University', city: 'Ojo, Lagos', category: 'State' },
  { code: 'UNN', fullName: 'University of Nigeria', city: 'Nsukka, Enugu', category: 'Federal' },
  { code: 'CU', fullName: 'Covenant University', city: 'Ota, Ogun', category: 'Private' },
  { code: 'FUTA', fullName: 'Federal University of Technology, Akure', city: 'Akure, Ondo', category: 'Federal' },
  { code: 'UNIBEN', fullName: 'University of Benin', city: 'Benin City, Edo', category: 'Federal' },
  { code: 'UNILORIN', fullName: 'University of Ilorin', city: 'Ilorin, Kwara', category: 'Federal' },
  { code: 'BUK', fullName: 'Bayero University Kano', city: 'Kano', category: 'Federal' },
  { code: 'ABUAD', fullName: 'Afe Babalola University', city: 'Ado-Ekiti, Ekiti', category: 'Private' },
  { code: 'BABCOCK', fullName: 'Babcock University', city: 'Ilishan-Remo, Ogun', category: 'Private' },
  { code: 'NILE', fullName: 'Nile University of Nigeria', city: 'Abuja, FCT', category: 'Private' },
  { code: 'BAZE', fullName: 'Baze University', city: 'Abuja, FCT', category: 'Private' },
  { code: 'PAU', fullName: 'Pan-Atlantic University', city: 'Lekki, Lagos', category: 'Private' },
  { code: 'RSU', fullName: 'Rivers State University', city: 'Port Harcourt, Rivers', category: 'State' },
  { code: 'DELSU', fullName: 'Delta State University', city: 'Abraka, Delta', category: 'State' },
  { code: 'LAUTECH', fullName: 'Ladoke Akintola University of Technology', city: 'Ogbomoso, Oyo', category: 'State' },
];

// Canonical NUC directory with verified official short forms (curated entries always win over Wikipedia parsing)
const CANONICAL = [
  // Federal & Uniformed
  ['AAAU', 'African Aviation and Aerospace University', 'Abuja, FCT', 'Federal'],
  ['ADUN', 'Admiralty University of Nigeria', 'Ibusa, Delta', 'Federal'],
  ['AE-FUNAI', 'Alex Ekwueme Federal University, Ndufu-Alike', 'Ikwo, Ebonyi', 'Federal'],
  ['AFIT', 'Air Force Institute of Technology', 'Kaduna', 'Federal'],
  ['AFUED', 'Adeyemi Federal University of Education', 'Ondo', 'Federal'],
  ['AIFUE', 'Alvan Ikoku Federal University of Education', 'Owerri, Imo', 'Federal'],
  ['ATBU', 'Abubakar Tafawa Balewa University', 'Bauchi', 'Federal'],
  ['DUFUHS', 'David Umahi Federal University of Health Sciences', 'Uburu, Ebonyi', 'Federal'],
  ['FUASK', 'Federal University of Applied Sciences Kachia', 'Kachia, Kaduna', 'Federal'],
  ['FUAZ', 'Federal University of Agriculture, Zuru', 'Zuru, Kebbi', 'Federal'],
  ['FUBK', 'Federal University Birnin Kebbi', 'Birnin Kebbi, Kebbi', 'Federal'],
  ['FUD', 'Federal University Dutse', 'Dutse, Jigawa', 'Federal'],
  ['FUDMA', 'Federal University Dutsin-Ma', 'Dutsin-Ma, Katsina', 'Federal'],
  ['FUE-KANO', 'Federal University of Education, Kano', 'Kano', 'Federal'],
  ['FUE-ZARIA', 'Federal University of Education, Zaria', 'Zaria, Kaduna', 'Federal'],
  ['FUEK', 'Yusuf Maitama Sule Federal University of Education', 'Kano', 'Federal'],
  ['FUEP', 'Federal University of Education, Pankshin', 'Pankshin, Plateau', 'Federal'],
  ['FUGASHUA', 'Federal University Gashua', 'Gashua, Yobe', 'Federal'],
  ['FUGUS', 'Federal University Gusau', 'Gusau, Zamfara', 'Federal'],
  ['FUHSA', 'Federal University of Health Sciences, Azare', 'Azare, Bauchi', 'Federal'],
  ['FUHSI', 'Federal University of Health Sciences, Ila-Orangun', 'Ila-Orangun, Osun', 'Federal'],
  ['FUHSK', 'Federal University of Health Sciences, Kwali', 'Kwali, FCT', 'Federal'],
  ['FUHSO', 'Federal University of Health Sciences, Otukpo', 'Otukpo, Benue', 'Federal'],
  ['FUKASHERE', 'Federal University Kashere', 'Kashere, Gombe', 'Federal'],
  ['FULAFIA', 'Federal University Lafia', 'Lafia, Nasarawa', 'Federal'],
  ['FULOKOJA', 'Federal University Lokoja', 'Lokoja, Kogi', 'Federal'],
  ['FUNAAB', 'Federal University of Agriculture, Abeokuta', 'Abeokuta, Ogun', 'Federal'],
  ['FUOTUOKE', 'Federal University Otuoke', 'Otuoke, Bayelsa', 'Federal'],
  ['FUOYE', 'Federal University Oye-Ekiti', 'Oye-Ekiti, Ekiti', 'Federal'],
  ['FUPRE', 'Federal University of Petroleum Resources', 'Effurun, Delta', 'Federal'],
  ['FUTB', 'Federal University of Technology, Babura', 'Babura, Jigawa', 'Federal'],
  ['FUTD', 'Federal University of Transportation, Daura', 'Daura, Katsina', 'Federal'],
  ['FUTIA', 'Federal University of Technology, Ikot Abasi', 'Ikot Abasi, Akwa Ibom', 'Federal'],
  ['FUTMINNA', 'Federal University of Technology, Minna', 'Minna, Niger', 'Federal'],
  ['FUTO', 'Federal University of Technology, Owerri', 'Owerri, Imo', 'Federal'],
  ['FUWUKARI', 'Federal University Wukari', 'Wukari, Taraba', 'Federal'],
  ['JOSTUM', 'Joseph Sarwuan Tarka University', 'Makurdi, Benue', 'Federal'],
  ['MAU', 'Modibbo Adama University', 'Yola, Adamawa', 'Federal'],
  ['MOUAU', 'Michael Okpara University of Agriculture', 'Umudike, Abia', 'Federal'],
  ['NAUB', 'Nigerian Army University Biu', 'Biu, Borno', 'Federal'],
  ['NDA', 'Nigerian Defence Academy', 'Kaduna', 'Federal'],
  ['NMU', 'Nigeria Maritime University', 'Okerenkoko, Delta', 'Federal'],
  ['NOUN', 'National Open University of Nigeria', 'Abuja, FCT', 'Federal'],
  ['POLAC', 'Nigeria Police Academy', 'Wudil, Kano', 'Federal'],
  ['UDUSOK', 'Usmanu Danfodiyo University', 'Sokoto', 'Federal'],
  ['UNIABUJA', 'University of Abuja', 'Gwagwalada, FCT', 'Federal'],
  ['UNICAL', 'University of Calabar', 'Calabar, Cross River', 'Federal'],
  ['UNIJOS', 'University of Jos', 'Jos, Plateau', 'Federal'],
  ['UNIMAID', 'University of Maiduguri', 'Maiduguri, Borno', 'Federal'],
  ['UNIPORT', 'University of Port Harcourt', 'Port Harcourt, Rivers', 'Federal'],
  ['UNIUYO', 'University of Uyo', 'Uyo, Akwa Ibom', 'Federal'],
  ['UNIZIK', 'Nnamdi Azikiwe University', 'Awka, Anambra', 'Federal'],

  // State Universities
  ['AAU', 'Ambrose Alli University', 'Ekpoma, Edo', 'State'],
  ['AAUA', 'Adekunle Ajasin University', 'Akungba-Akoko, Ondo', 'State'],
  ['ABSU', 'Abia State University', 'Uturu, Abia', 'State'],
  ['ADSU', 'Adamawa State University', 'Mubi, Adamawa', 'State'],
  ['ADUSTECH', 'Aliko Dangote University of Science and Technology', 'Wudil, Kano', 'State'],
  ['AKSU', 'Akwa Ibom State University', 'Ikot Akpaden, Akwa Ibom', 'State'],
  ['AKUM', 'Abdulkadir Kure University', 'Minna, Niger', 'State'],
  ['BMU', 'Bayelsa Medical University', 'Yenagoa, Bayelsa', 'State'],
  ['BOSU', 'Borno State University', 'Maiduguri, Borno', 'State'],
  ['BOUESTI', 'Bamidele Olumilua University of Education, Science and Technology', 'Ikere-Ekiti, Ekiti', 'State'],
  ['BSU', 'Benue State University', 'Makurdi, Benue', 'State'],
  ['COOU', 'Chukwuemeka Odumegwu Ojukwu University', 'Uli, Anambra', 'State'],
  ['CUSTECH', 'Confluence University of Science and Technology', 'Osara, Kogi', 'State'],
  ['DOU', 'Dennis Osadebay University', 'Asaba, Delta', 'State'],
  ['DSUST', 'Delta State University of Science and Technology', 'Ozoro, Delta', 'State'],
  ['EAUED', 'Emmanuel Alayande University of Education', 'Oyo', 'State'],
  ['EBSU', 'Ebonyi State University', 'Abakaliki, Ebonyi', 'State'],
  ['EDSU', 'Edo State University Uzairue', 'Iyamho, Edo', 'State'],
  ['EKSU', 'Ekiti State University', 'Ado-Ekiti, Ekiti', 'State'],
  ['ESUT', 'Enugu State University of Science and Technology', 'Enugu', 'State'],
  ['GSU', 'Gombe State University', 'Gombe', 'State'],
  ['GSUST', 'Gombe State University of Science and Technology', 'Kumo, Gombe', 'State'],
  ['IAUE', 'Ignatius Ajuru University of Education', 'Port Harcourt, Rivers', 'State'],
  ['IBBUL', 'Ibrahim Badamasi Babangida University', 'Lapai, Niger', 'State'],
  ['IMSU', 'Imo State University', 'Owerri, Imo', 'State'],
  ['KASU', 'Kaduna State University', 'Kaduna', 'State'],
  ['KOMU', 'Kingsley Ozumba Mbadiwe University', 'Ideato, Imo', 'State'],
  ['KSUSTA', 'Kebbi State University of Science and Technology', 'Aliero, Kebbi', 'State'],
  ['KWASU', 'Kwara State University', 'Malete, Kwara', 'State'],
  ['LASUED', 'Lagos State University of Education', 'Ijanikin, Lagos', 'State'],
  ['LASUSTECH', 'Lagos State University of Science and Technology', 'Ikorodu, Lagos', 'State'],
  ['NDU', 'Niger Delta University', 'Wilberforce Island, Bayelsa', 'State'],
  ['NSUK', 'Nasarawa State University', 'Keffi, Nasarawa', 'State'],
  ['OAUSTECH', 'Olusegun Agagu University of Science and Technology', 'Okitipupa, Ondo', 'State'],
  ['OOU', 'Olabisi Onabanjo University', 'Ago-Iwoye, Ogun', 'State'],
  ['PAAU', 'Prince Abubakar Audu University', 'Anyigba, Kogi', 'State'],
  ['PLASU', 'Plateau State University', 'Bokkos, Plateau', 'State'],
  ['SAZU', "Sa'adu Zungur University (formerly BASUG)", 'Gadau, Bauchi', 'State'],
  ['SLU', 'Sule Lamido University', 'Kafin Hausa, Jigawa', 'State'],
  ['SSU', 'Sokoto State University', 'Sokoto', 'State'],
  ['SUMAS', 'State University of Medical and Applied Sciences', 'Igbo-Eno, Enugu', 'State'],
  ['TASUED', 'Tai Solarin University of Education', 'Ijebu-Ode, Ogun', 'State'],
  ['TECH-U', 'Abiola Ajimobi Technical University', 'Ibadan, Oyo', 'State'],
  ['TSU', 'Taraba State University', 'Jalingo, Taraba', 'State'],
  ['UAES', 'University of Agriculture and Environmental Sciences', 'Umuagwo, Imo', 'State'],
  ['UAT', 'University of Africa, Toru-Orua', 'Toru-Orua, Bayelsa', 'State'],
  ['UMYU', "Umaru Musa Yar'adua University", 'Katsina', 'State'],
  ['UNICROSS', 'University of Cross River State', 'Calabar, Cross River', 'State'],
  ['UNIDEL', 'University of Delta', 'Agbor, Delta', 'State'],
  ['UNILESA', 'University of Ilesa', 'Ilesa, Osun', 'State'],
  ['UNIMED', 'University of Medical Sciences', 'Ondo City, Ondo', 'State'],
  ['UNIOSUN', 'Osun State University', 'Osogbo, Osun', 'State'],
  ['YSU', 'Yobe State University', 'Damaturu, Yobe', 'State'],
  ['YUMSUK', 'Yusuf Maitama Sule University', 'Kano', 'State'],
  ['ZAMSUT', 'Zamfara State University', 'Talata Mafara, Zamfara', 'State'],

  // Private Universities
  ['ACU', 'Ajayi Crowther University', 'Oyo', 'Private'],
  ['AHU', 'Al-Hikmah University', 'Ilorin, Kwara', 'Private'],
  ['AJU', 'Arthur Jarvis University', 'Akpabuyo, Cross River', 'Private'],
  ['ALANSAR', 'Al-Ansar University', 'Maiduguri, Borno', 'Private'],
  ['ALISTIQ', 'Al-Istiqama University', 'Sumaila, Kano', 'Private'],
  ['ALMUHIB', 'Al-Muhibbah Open University', 'Abuja, FCT', 'Private'],
  ['AMADEUS', 'Amadeus University', 'Amizi, Abia', 'Private'],
  ['AMU', 'Ave Maria University', 'Piyanko, Nasarawa', 'Private'],
  ['ANCHOR', 'Anchor University', 'Ayobo, Lagos', 'Private'],
  ['APU', 'Ahman Pategi University', 'Pategi, Kwara', 'Private'],
  ['ATIBA', 'Atiba University', 'Oyo', 'Private'],
  ['AUE', 'Adeleke University', 'Ede, Osun', 'Private'],
  ['AUGUSTINE', 'Augustine University', 'Ilara-Epe, Lagos', 'Private'],
  ['AUK', 'Al-Qalam University', 'Katsina', 'Private'],
  ['AUN', 'American University of Nigeria', 'Yola, Adamawa', 'Private'],
  ['AUO', 'Achievers University', 'Owo, Ondo', 'Private'],
  ['AUST', 'African University of Science and Technology', 'Abuja, FCT', 'Private'],
  ['AZMAN', 'Azman University', 'Kano', 'Private'],
  ['BELLSTECH', 'Bells University of Technology', 'Ota, Ogun', 'Private'],
  ['BINGHAM', 'Bingham University', 'New Karu, Nasarawa', 'Private'],
  ['BIU', 'Benson Idahosa University', 'Benin City, Edo', 'Private'],
  ['BOWEN', 'Bowen University', 'Iwo, Osun', 'Private'],
  ['BRITCAN', 'British Canadian University', 'Obudu, Cross River', 'Private'],
  ['CANUN', 'Canadian University of Nigeria', 'Abuja, FCT', 'Private'],
  ['CARITAS', 'Caritas University', 'Amorji-Nike, Enugu', 'Private'],
  ['CCU', 'Coal City University', 'Enugu', 'Private'],
  ['CCUK', 'Capital City University', 'Kano', 'Private'],
  ['CETEP', 'CETEP City University', 'Yaba, Lagos', 'Private'],
  ['CHSUO', 'College of Health Sciences University, Okpoga', 'Okpoga, Benue', 'Private'],
  ['CLARET', 'Claretian University of Nigeria', 'Nekede, Imo', 'Private'],
  ['CLIFFORD', 'Clifford University', 'Owerrinta, Abia', 'Private'],
  ['CLU', 'Chrisland University', 'Abeokuta, Ogun', 'Private'],
  ['COSMO', 'Cosmopolitan University', 'Abuja, FCT', 'Private'],
  ['CROWN', 'Crown Hill University', 'Eiyenkorin, Kwara', 'Private'],
  ['CRU', 'Crawford University', 'Igbesa, Ogun', 'Private'],
  ['CUAB', 'Crescent University', 'Abeokuta, Ogun', 'Private'],
  ['CUL', 'Caleb University', 'Imota, Lagos', 'Private'],
  ['DOMINION', 'Dominion University', 'Ibadan, Oyo', 'Private'],
  ['DUI', 'Dominican University', 'Ibadan, Oyo', 'Private'],
  ['ECU', 'Edwin Clark University', 'Kiagbodo, Delta', 'Private'],
  ['EDUSOKO', 'Edusoko University', 'Bida, Niger', 'Private'],
  ['EKOUNIMED', 'Eko University of Medical and Health Sciences', 'Ijanikin, Lagos', 'Private'],
  ['ELIZADE', 'Elizade University', 'Ilara-Mokin, Ondo', 'Private'],
  ['ELRAZI', 'Elrazi Medical University', 'Kano', 'Private'],
  ['EVANGEL', 'Evangel University', 'Akaeze, Ebonyi', 'Private'],
  ['FRANCONG', 'Franco-British International University', 'Kaduna', 'Private'],
  ['FUO', 'Fountain University', 'Osogbo, Osun', 'Private'],
  ['GERAR', 'Gerar University of Medical Sciences', 'Imope-Ijebu, Ogun', 'Private'],
  ['GFU', 'Greenfield University', 'Kaduna', 'Private'],
  ['GOUNI', 'Godfrey Okoye University', 'Ugwuomu-Nike, Enugu', 'Private'],
  ['GUU', 'Gregory University', 'Uturu, Abia', 'Private'],
  ['HAVILLA', 'Havilla University', 'Nde-Ikom, Cross River', 'Private'],
  ['HENSARD', 'Hensard University', 'Toru-Orua, Bayelsa', 'Private'],
  ['HILLSIDE', 'Hillside University of Science and Technology', 'Okemesi, Ekiti', 'Private'],
  ['HMU', 'Hallmark University', 'Ijebu-Itele, Ogun', 'Private'],
  ['HUDA', 'Huda University', 'Gusau, Zamfara', 'Private'],
  ['ICONIC', 'Iconic Open University', 'Sokoto', 'Private'],
  ['ISAACB', 'Isaac Balami University of Aeronautics', 'Lagos', 'Private'],
  ['IUO', 'Igbinedion University', 'Okada, Edo', 'Private'],
  ['JABU', 'Joseph Ayo Babalola University', 'Ikeji-Arakeji, Osun', 'Private'],
  ['JAMESHOPE', 'James Hope University', 'Lekki, Lagos', 'Private'],
  ['JEWELS', 'Jewels University', 'Gombe', 'Private'],
  ['KARLKUMM', 'Karl-Kumm University', 'Vom, Plateau', 'Private'],
  ['KDU', 'Kola Daisi University', 'Ibadan, Oyo', 'Private'],
  ['KU', 'Kings University', 'Ode-Omu, Osun', 'Private'],
  ['KUM', 'Khadija University', 'Majia, Jigawa', 'Private'],
  ['KWU', 'Kwararafa University', 'Wukari, Taraba', 'Private'],
  ['LCU', 'Lead City University', 'Ibadan, Oyo', 'Private'],
  ['LEGACY', 'Legacy University', 'Okija, Anambra', 'Private'],
  ['LIGHTHSE', 'Lighthouse University', 'Evbuobanosa, Edo', 'Private'],
  ['LMU', 'Landmark University', 'Omu-Aran, Kwara', 'Private'],
  ['LUXMUNDI', 'Lux Mundi University', 'Umuahia, Abia', 'Private'],
  ['MAAUN', 'Maryam Abacha American University of Nigeria', 'Kano', 'Private'],
  ['MADONNA', 'Madonna University', 'Elele, Rivers', 'Private'],
  ['MADUKA', 'Maduka University', 'Ekwegbe, Enugu', 'Private'],
  ['MARANATHA', 'Maranatha University', 'Mgbidi, Imo', 'Private'],
  ['MARGARET', 'Margaret Lawrence University', 'Galilee, Delta', 'Private'],
  ['MCIU', 'Michael and Cecilia Ibru University', 'Owhrode, Delta', 'Private'],
  ['MCU', 'McPherson University', 'Seriki Sotayo, Ogun', 'Private'],
  ['MERCYMED', 'Mercy Medical University', 'Iwo, Osun', 'Private'],
  ['MEWAR', 'Mewar International University', 'Masaka, Nasarawa', 'Private'],
  ['MILLS', 'Millennium City University', 'Kaduna', 'Private'],
  ['MINARET', 'Minaret University', 'Ikirun, Osun', 'Private'],
  ['MIVA', 'Miva Open University', 'Abuja, FCT', 'Private'],
  ['MKU', 'Muhammad Kamalud-deen University', 'Ilorin, Kwara', 'Private'],
  ['MTU', 'Mountain Top University', 'Makogi Oba, Ogun', 'Private'],
  ['MUDIAME', 'Mudiame University', 'Irrua, Edo', 'Private'],
  ['NBU', 'Nigerian British University', 'Asa, Abia', 'Private'],
  ['NEU', 'North-Eastern University', 'Gombe', 'Private'],
  ['NEWGATE', 'Newgate University', 'Minna, Niger', 'Private'],
  ['NOK', 'Nok University', 'Kachia, Kaduna', 'Private'],
  ['NOVENA', 'Novena University', 'Ogume, Delta', 'Private'],
  ['NUTM', 'Nigerian University of Technology and Management', 'Apapa, Lagos', 'Private'],
  ['NWUSOK', 'Northwest University Sokoto', 'Sokoto', 'Private'],
  ['OBONG', 'Obong University', 'Obong Ntak, Akwa Ibom', 'Private'],
  ['OJAJA', 'Ojaja University', 'Eiyenkorin, Kwara', 'Private'],
  ['OUI', 'Oduduwa University', 'Ipetumodu, Osun', 'Private'],
  ['PAUL', 'Paul University', 'Awka, Anambra', 'Private'],
  ['PCU', 'Precious Cornerstone University', 'Ibadan, Oyo', 'Private'],
  ['PENRES', 'Pen Resource University', 'Gombe', 'Private'],
  ['PETER', 'Peter University', 'Achalla-Onneh, Anambra', 'Private'],
  ['PHILOMATH', 'Philomath University', 'Kuje, FCT', 'Private'],
  ['PHOENIX', 'Phoenix University', 'Agwada, Nasarawa', 'Private'],
  ['PMUK', 'Phoenix Medical University', 'Kano', 'Private'],
  ['PRIME', 'Prime University', 'Kuje, FCT', 'Private'],
  ['PUE', 'Peaceland University', 'Enugu', 'Private'],
  ['PUMS', 'PAMO University of Medical Sciences', 'Port Harcourt, Rivers', 'Private'],
  ['RAYHAAN', 'Rayhaan University', 'Birnin Kebbi, Kebbi', 'Private'],
  ['RHEMA', 'Rhema University', 'Aba, Abia', 'Private'],
  ['RITMAN', 'Ritman University', 'Ikot Ekpene, Akwa Ibom', 'Private'],
  ['RNU', 'Renaissance University', 'Ugbawka, Enugu', 'Private'],
  ['RUN', "Redeemer's University", 'Ede, Osun', 'Private'],
  ['SAISA', 'Saisa University of Medical Sciences', 'Sokoto', 'Private'],
  ['SALEM', 'Salem University', 'Lokoja, Kogi', 'Private'],
  ['SAU', 'Samuel Adegboyega University', 'Ogwa, Edo', 'Private'],
  ['SHANAHAN', 'Shanahan University', 'Onitsha, Anambra', 'Private'],
  ['SMU', 'Sam Maris University', 'Supare, Ondo', 'Private'],
  ['SPORTSU', 'Sports University of Nigeria', 'Idumuje-Ugboko, Delta', 'Private'],
  ['SUMMIT', 'Summit University', 'Offa, Kwara', 'Private'],
  ['SUN', 'Skyline University Nigeria', 'Kano', 'Private'],
  ['TANSIAN', 'Tansian University', 'Umunya, Anambra', 'Private'],
  ['TAU', 'Thomas Adewumi University', 'Oko, Kwara', 'Private'],
  ['TOPFAITH', 'Topfaith University', 'Mkpatak, Akwa Ibom', 'Private'],
  ['TRINITY', 'Trinity University', 'Yaba, Lagos', 'Private'],
  ['UNICHRIS', 'Christopher University', 'Mowe, Ogun', 'Private'],
  ['UNIHEZ', 'Hezekiah University', 'Umudi, Imo', 'Private'],
  ['UNIMKAR', 'University of Mkar', 'Mkar, Benue', 'Private'],
  ['UNINIGER', 'University on the Niger', 'Umunya, Anambra', 'Private'],
  ['UOFFA', 'University of Offa', 'Offa, Kwara', 'Private'],
  ['VENITE', 'Venite University', 'Iloro-Ekiti, Ekiti', 'Private'],
  ['VISION', 'Vision University', 'Ikogbo, Ogun', 'Private'],
  ['VUNA', 'Veritas University', 'Bwari, FCT', 'Private'],
  ['WDU', 'Western Delta University', 'Oghara, Delta', 'Private'],
  ['WIGWE', 'Wigwe University', 'Isiokpo, Rivers', 'Private'],
  ['WSU', 'Wellspring University', 'Evbuobanosa, Edo', 'Private'],
  ['WUI', 'Westland University', 'Iwo, Osun', 'Private'],
  ['WUO', 'Wesley University', 'Ondo', 'Private'],
];

async function fetchWikiEntries() {
  try {
    const res = await fetch('https://en.wikipedia.org/w/api.php?action=parse&page=List_of_universities_in_Nigeria&prop=wikitext&format=json', {
      headers: { 'User-Agent': 'KruzCampusDirectory/1.0 (https://app.kruzsocial.xyz; support@kruzsocial.xyz)' },
      signal: AbortSignal.timeout(10000),
    });
    const data = await res.json();
    const wt = data?.parse?.wikitext?.['*'] || '';
    const rows = [];
    let currentSection = 'Federal';
    for (const line of wt.split(/\r?\n/)) {
      const secMatch = line.match(/^==\s*([^=]+?)\s*==$/);
      if (secMatch) {
        currentSection = secMatch[1];
        continue;
      }
      if (!line.startsWith('|') || line.startsWith('|-') || line.startsWith('|}')) continue;
      if (!line.toLowerCase().includes('university') && !line.toLowerCase().includes('academy') && !line.toLowerCase().includes('institute')) continue;
      const cols = line.slice(1).split('||').map((c) => cleanWiki(c));
      const name = cols[0];
      if (!name || name.length < 5 || name.startsWith('Name')) continue;
      const state = cols[1] || '';
      const rawCode = cols[2] || '';
      const loc = (cols[3] || '').replace(/^\|/, '').trim();
      const funding = cols[4] || '';
      const category = normalizeCategory(funding, currentSection);
      const city = loc && state && !loc.toLowerCase().includes(state.toLowerCase()) ? `${loc}, ${state}` : (loc || state || 'Nigeria');
      const code = deriveCode(name, rawCode);
      rows.push({ code, fullName: name, city, category });
    }
    return rows;
  } catch (err) {
    console.warn('Wiki fetch warning:', err.message);
    return [];
  }
}

async function fetchPolyAndCollegeEntries() {
  const results = [];
  const fetchPage = async (page) => {
    try {
      const res = await fetch(`https://en.wikipedia.org/w/api.php?action=parse&page=${page}&prop=wikitext&format=json`, {
        headers: { 'User-Agent': 'KruzCampusDirectory/1.0 (https://app.kruzsocial.xyz; support@kruzsocial.xyz)' },
        signal: AbortSignal.timeout(12000),
      });
      const data = await res.json();
      return data?.parse?.wikitext?.['*'] || '';
    } catch (err) {
      console.warn(`${page} fetch warning:`, err.message);
      return '';
    }
  };

  const makeCode = (name, type) => {
    const clean = name.replace(/\(.*?\)/g, ' ').replace(/[^A-Za-z0-9\s-]/g, ' ').trim();
    const lower = clean.toLowerCase();
    // Well-known Nigerian short codes
    if (lower.includes('yaba college of technology')) return 'YABATECH';
    if (lower.includes('kaduna polytechnic')) return 'KADPOLY';
    if (lower.includes('auchi polytechnic')) return 'AUCHIPOLY';
    if (lower.includes('the polytechnic, ibadan') || lower === 'polytechnic ibadan') return 'POLYIBADAN';
    if (lower.includes('institute of management and technology')) return 'IMTENUGU';
    if (lower.includes('kwara state polytechnic')) return 'KWARAPOLY';
    if (lower.includes('rufus giwa')) return 'RUGIPO';
    if (lower.includes('ogbonnaya onu') || lower.includes('abia state polytechnic')) return 'ABIAPOLY';
    if (lower.includes('federal polytechnic, nekede') || lower.includes('federal polytechnic nekede')) return 'FPNO';
    if (lower.includes('federal polytechnic, ilaro') || lower.includes('federal polytechnic ilaro')) return 'FPI';
    if (lower.includes('federal polytechnic, oko') || lower.includes('federal polytechnic oko')) return 'FPO';
    if (lower.includes('federal polytechnic, bida') || lower.includes('federal polytechnic bida')) return 'FPB';
    if (lower.includes('federal polytechnic, ede') || lower.includes('federal polytechnic ede')) return 'FPE';
    if (lower.includes('federal polytechnic, ado-ekiti') || lower.includes('federal polytechnic ado-ekiti')) return 'FPA';
    if (lower.includes('federal polytechnic, bauchi') || lower.includes('federal polytechnic bauchi')) return 'FPTB';
    if (lower.includes('federal polytechnic, offa') || lower.includes('federal polytechnic offa')) return 'FEDPOFFA';
    if (lower.includes('federal polytechnic, idah') || lower.includes('federal polytechnic idah')) return 'FEPODA';
    if (lower.includes('federal polytechnic, mubi') || lower.includes('federal polytechnic mubi')) return 'FPM';
    if (lower.includes('federal polytechnic, nasarawa') || lower.includes('federal polytechnic nasarawa')) return 'FPN';
    if (lower.includes('federal polytechnic, damaturu') || lower.includes('federal polytechnic damaturu')) return 'FEDPODAM';
    if (lower.includes('federal polytechnic, daura') || lower.includes('federal polytechnic daura')) return 'FEDPOLYDAURA';
    if (lower.includes('federal polytechnic, ile-oluji') || lower.includes('federal polytechnic ile-oluji')) return 'FEDPOLEL';
    if (lower.includes('akanu ibiam')) return 'AIFPU';
    if (lower.includes('hussaini adamu')) return 'HAFEDPOLY';
    if (lower.includes('waziri umaru')) return 'WUFPBK';
    if (lower.includes('moshood abiola polytechnic')) return 'MAPOLY';
    if (lower.includes('ogun state institute of technology')) return 'OGITECH';
    if (lower.includes('osun state college of technology')) return 'OSCOTECH';
    if (lower.includes('osun state polytechnic')) return 'OSPOLY';
    if (lower.includes('ken saro-wiwa')) return 'KENPOLY';
    if (lower.includes('capt. elechi amadi') || lower.includes('elechi amadi')) return 'CEAPOLY';
    if (lower.includes('delta state polytechnic, otefe') || lower.includes('otefe-oghara')) return 'DESPO';
    if (lower.includes('delta state polytechnic, ogwashi')) return 'DSPG';
    if (lower.includes('benue state polytechnic')) return 'BENPOLY';
    if (lower.includes('kano state polytechnic')) return 'KANOPOLY';
    if (lower.includes('nuhu bamalli')) return 'NUBAPOLY';
    if (lower.includes('abdu gusau')) return 'AGP';
    if (lower.includes('edo state polytechnic')) return 'EDOPOLY';
    if (lower.includes('abraham adesanya')) return 'AAPOLY';
    if (lower.includes('gateway') && lower.includes('polytechnic')) return 'GAPOSA';
    if (lower.includes('ramat polytechnic')) return 'RAMATPOLY';
    if (lower.includes('plateau state polytechnic')) return 'PLAPOLY';
    if (lower.includes('katsina state') && lower.includes('hassan usman')) return 'HUKPOLY';
    if (lower.includes('kogi state polytechnic')) return 'KSP';
    if (lower.includes('federal college of education (special), oyo')) return 'FCESOYO';
    if (lower.includes('federal college of education (technical), akoka')) return 'FCETAKOKA';
    if (lower.includes('federal college of education (technical), asaba')) return 'FCETASABA';
    if (lower.includes('federal college of education (technical), bichi')) return 'FCETBICHI';
    if (lower.includes('federal college of education (technical), gombe')) return 'FCETGOMBE';
    if (lower.includes('federal college of education (technical), gusau')) return 'FCETGUSAU';
    if (lower.includes('federal college of education (technical), omoku')) return 'FCETOMOKU';
    if (lower.includes('federal college of education (technical), potiskum')) return 'FCETPOT';
    if (lower.includes('federal college of education (technical), umunze')) return 'FCETUMUNZE';
    if (lower.includes('federal college of education, abeokuta')) return 'FCEABK';
    if (lower.includes('federal college of education, kano')) return 'FCEKANO';
    if (lower.includes('federal college of education, zaria')) return 'FCEZARIA';
    if (lower.includes('federal college of education, okene')) return 'FCEOKENE';
    if (lower.includes('federal college of education, yola')) return 'FCEYOLA';
    if (lower.includes('federal college of education, katsina')) return 'FCEKT';
    if (lower.includes('federal college of education, kontagora')) return 'FCEKG';
    if (lower.includes('federal college of education, obudu')) return 'FCEOBUDU';
    if (lower.includes('federal college of education, eha-amufu')) return 'FCEEHA';
    if (lower.includes('federal college of education, iwo')) return 'FCEIWO';
    if (lower.includes('federal college of education, ididep')) return 'FCEIDIDEP';
    if (lower.includes('fct college of education')) return 'FCTCOE';
    if (lower.includes('shehu shagari college')) return 'SSCOE';
    if (lower.includes('nwafor orizu')) return 'NOCEN';
    if (lower.includes('college of education, warri')) return 'COEWARRI';
    if (lower.includes('college of education, ilorin')) return 'COEDILORIN';
    if (lower.includes('kwara state college of education, ilorin')) return 'KWCOEI';
    if (lower.includes('michael otedola')) return 'MOCPED';
    if (lower.includes('st. augustine college of education')) return 'SACOED';
    if (lower.includes('sa\'adatu rimi')) return 'SRCOE';
    const prefix = type === 'Polytechnic' ? 'PL' : 'CE';
    const words = clean.split(/\s+/).filter((w) => w && !['of', 'and', 'for', 'the', 'in', 'at'].includes(w.toLowerCase()));
    const raw = words.map((w) => w[0]).join('').toUpperCase();
    const base = (raw.length >= 3 ? raw : `${prefix}${clean.replace(/[^A-Za-z0-9]/g, '').toUpperCase().slice(0, 6)}`).slice(0, 10);
    return base;
  };

  const cleanLoc = (s) => cleanWiki(s).replace(/^\[+/, '').replace(/\|.*$/, '').trim();

  // 1. Parse Polytechnics
  const pwt = await fetchPage('List_of_polytechnics_in_Nigeria');
  let pSec = '';
  let cur = [];
  const flushPoly = () => {
    if (cur.length >= 2) {
      const cols = cur.map(cleanWiki);
      const name = (cols[0] || '').trim();
      const state = cleanLoc(cols[1] || '').replace(/\s*State$/i, '').trim();
      const loc = cleanLoc(cols[2] || '');
      if (name && name.length >= 4 && !/^name$/i.test(name) && !name.startsWith('!')) {
        const lowerName = name.toLowerCase();
        // Skip duplicate Air Force Institute (already in universities)
        if (!lowerName.includes('air force institute of technology')) {
          const cat = pSec.toLowerCase().includes('private') ? 'Private' : pSec.toLowerCase().includes('state') ? 'State' : 'Federal';
          const city = loc && state && !loc.toLowerCase().includes(state.toLowerCase()) ? `${loc}, ${state}` : (loc || state || 'Nigeria');
          results.push({ code: makeCode(name, 'Polytechnic'), fullName: name, city, category: cat, institutionType: 'Polytechnic' });
        }
      }
    }
    cur = [];
  };
  for (const raw of pwt.split(/\r?\n/)) {
    const line = raw.trim();
    const sm = line.match(/^==\s*([^=]+?)\s*==$/);
    if (sm) { flushPoly(); pSec = sm[1].trim(); continue; }
    if (['nursing', 'see also', 'external', 'references'].some((k) => pSec.toLowerCase().includes(k))) continue;
    if (line.startsWith('|-') || line.startsWith('|}')) { flushPoly(); continue; }
    if (line.startsWith('|') && !line.startsWith('|+') && !line.startsWith('{|')) {
      const body = line.slice(1);
      if (body.includes('||')) cur.push(...body.split('||'));
      else cur.push(body);
    }
  }
  flushPoly();

  // 2. Parse Colleges of Education (both tables and bulleted state list)
  const cwt = await fetchPage('List_of_colleges_of_education_in_Nigeria');
  let cSec = '';
  cur = [];
  const flushCol = () => {
    if (cur.length >= 2) {
      const cols = cur.map(cleanWiki);
      const name = (cols[0] || '').trim();
      if (name && name.length >= 5 && !/^institution$/i.test(name) && !name.startsWith('!')) {
        const lower = name.toLowerCase();
        // Skip upgraded Federal Universities of Education already in universities list
        if (!lower.includes('adeyemi college') && !lower.includes('alvan ikoku')) {
          const loc = cleanLoc(cols[1] || '');
          const typeCol = (cols[2] || '').toLowerCase();
          const state = cleanLoc(cols[3] || '').replace(/\s*State$/i, '').trim();
          const cat = typeCol.includes('private') || cSec.toLowerCase().includes('private')
            ? 'Private'
            : typeCol.includes('state') || cSec.toLowerCase().includes('state')
              ? 'State'
              : 'Federal';
          const city = loc && state && !loc.toLowerCase().includes(state.toLowerCase()) ? `${loc}, ${state}` : (loc || state || 'Nigeria');
          results.push({ code: makeCode(name, 'College'), fullName: name, city, category: cat, institutionType: 'College' });
        }
      }
    }
    cur = [];
  };
  for (const raw of cwt.split(/\r?\n/)) {
    const line = raw.trim();
    const sm = line.match(/^==\s*([^=]+?)\s*==$/);
    if (sm) { flushCol(); cSec = sm[1].trim(); continue; }
    if (['see also', 'references'].some((k) => cSec.toLowerCase().includes(k))) continue;
    if (cSec.toLowerCase().includes('state') && line.startsWith('*')) {
      const name = cleanWiki(line.replace(/^\*+\s*/, ''));
      if (name && name.length >= 6) {
        const lower = name.toLowerCase();
        if (!lower.includes('adeniran ogunsanya')) {
          results.push({ code: makeCode(name, 'College'), fullName: name, city: 'Nigeria', category: 'State', institutionType: 'College' });
        }
      }
      continue;
    }
    if (line.startsWith('|-') || line.startsWith('|}')) { flushCol(); continue; }
    if (line.startsWith('|') && !line.startsWith('|+') && !line.startsWith('{|')) {
      const body = line.slice(1);
      if (body.includes('||')) cur.push(...body.split('||'));
      else cur.push(body);
    }
  }
  flushCol();
  return results;
}

const wikiRows = await fetchWikiEntries();
const polyColRows = await fetchPolyAndCollegeEntries();
const seenNames = new Set();
const usedCodes = new Set();
const finalList = [];
const collisions = [];

function addEntry(entry, allowAutoSuffix = false) {
  const norm = normalizeName(entry.fullName);
  if (!norm || seenNames.has(norm)) return false;
  const instType = entry.code === 'ALL' ? 'All' : (entry.institutionType || 'University');
  let baseCode = entry.code.replace(/[^A-Za-z0-9-]/g, '').toUpperCase().slice(0, 12) || (instType === 'Polytechnic' ? 'POLY' : instType === 'College' ? 'COE' : 'UNI');
  let code = baseCode;
  if (usedCodes.has(code)) {
    if (!allowAutoSuffix) {
      collisions.push({ code, fullName: entry.fullName });
      return false;
    }
    // Disambiguate cleanly with deterministic short suffix (e.g. from city/state or ordinal)
    const cityTag = String(entry.city || '').replace(/[^A-Za-z]/g, '').toUpperCase().slice(0, 3);
    if (cityTag && !usedCodes.has(`${baseCode.slice(0, 8)}-${cityTag}`)) {
      code = `${baseCode.slice(0, 8)}-${cityTag}`;
    } else {
      let n = 2;
      while (usedCodes.has(`${baseCode.slice(0, 9)}${n}`)) n += 1;
      code = `${baseCode.slice(0, 9)}${n}`;
    }
  }
  seenNames.add(norm);
  usedCodes.add(code);
  finalList.push({
    code,
    fullName: entry.fullName.replace(/\s+/g, ' ').trim(),
    city: (entry.city || 'Nigeria').replace(/\s+/g, ' ').replace(/,\s*([^,]+),\s*\1\.?$/i, ', $1').trim(),
    studentsCount: '',
    category: entry.category,
    institutionType: instType,
  });
  return true;
}

// 1. Flagships first (pinned order)
PINNED_FLAGSHIPS.forEach((f) => addEntry(f, false));

// 2. Canonical NUC curated list next (official short forms always win!)
CANONICAL
  .map(([code, fullName, city, category]) => ({ code, fullName, city, category, institutionType: 'University' }))
  .sort((a, b) => a.fullName.localeCompare(b.fullName))
  .forEach((item) => addEntry(item, false));

// 3. Only truly new non-duplicate Wikipedia university rows
const wikiAdded = [];
wikiRows
  .sort((a, b) => a.fullName.localeCompare(b.fullName))
  .forEach((item) => {
    if (addEntry({ ...item, institutionType: 'University' }, false)) wikiAdded.push(`${item.code}: ${item.fullName}`);
  });

// 4. All Nigerian Polytechnics & Colleges of Education (NBTE / NCCE)
const polyAdded = [];
const colAdded = [];
polyColRows
  .sort((a, b) => a.fullName.localeCompare(b.fullName))
  .forEach((item) => {
    if (addEntry(item, true)) {
      if (item.institutionType === 'Polytechnic') polyAdded.push(item.fullName);
      else colAdded.push(item.fullName);
    }
  });

const counts = {
  total: finalList.length - 1,
  University: finalList.filter((x) => x.institutionType === 'University').length,
  Polytechnic: finalList.filter((x) => x.institutionType === 'Polytechnic').length,
  College: finalList.filter((x) => x.institutionType === 'College').length,
  Federal: finalList.filter((x) => x.category === 'Federal').length,
  State: finalList.filter((x) => x.category === 'State').length,
  Private: finalList.filter((x) => x.category === 'Private').length,
};

const logoMapPath = path.join(__dirname, 'nigerian-campus-logos.json');
const verifiedLogoMap = fs.existsSync(logoMapPath)
  ? JSON.parse(fs.readFileSync(logoMapPath, 'utf8'))
  : {};

function escKt(s) { return s.replace(/\\/g, '\\\\').replace(/"/g, '\\"'); }
function escTs(s) { return s.replace(/\\/g, '\\\\').replace(/'/g, "\\'"); }

const ktLines = [
  'package com.kruz.app.model',
  '',
  '/**',
  ` * Complete Nigerian tertiary institutions directory (${counts.total} institutions: ${counts.University} Universities, ${counts.Polytechnic} Polytechnics, ${counts.College} Colleges of Education — ${counts.Federal} Federal, ${counts.State} State, ${counts.Private} Private).`,
  ' * Generated by scripts/build-nigerian-universities.mjs.',
  ' */',
  'val NIGERIAN_UNIVERSITIES: List<CampusInfo> = listOf(',
  ...finalList.map(
    (u) => `    CampusInfo("${escKt(u.code)}", "${escKt(u.fullName)}", "${escKt(u.city)}", "", "${escKt(u.category)}", "${escKt(u.institutionType)}", "${escKt(verifiedLogoMap[u.code] || '')}"),`,
  ),
  ')',
  '',
];
fs.writeFileSync(path.join(root, 'android/app/src/main/java/com/kruz/app/model/NigerianUniversities.kt'), ktLines.join('\n'), 'utf8');

const tsLines = [
  "import type { CampusInfo } from '../types';",
  '',
  `/** Complete Nigerian tertiary institutions directory (${counts.total} institutions: ${counts.University} Universities, ${counts.Polytechnic} Polytechnics, ${counts.College} Colleges of Education — ${counts.Federal} Federal, ${counts.State} State, ${counts.Private} Private). */`,
  'export const NIGERIAN_UNIVERSITIES: CampusInfo[] = [',
  ...finalList.map(
    (u) => `  { code: '${escTs(u.code)}', fullName: '${escTs(u.fullName)}', city: '${escTs(u.city)}', studentsCount: '', category: '${escTs(u.category)}', institutionType: '${escTs(u.institutionType)}', logoUrl: '${escTs(verifiedLogoMap[u.code] || '')}' },`,
  ),
  '];',
  '',
];
fs.writeFileSync(path.join(root, 'web/src/data/nigerianUniversities.ts'), tsLines.join('\n'), 'utf8');

const websiteTsLines = [
  "import type { WebsiteCampusInfo } from '../utils/campusFilter';",
  "export { OTHER_CAMPUS_OPTION, type WebsiteCampusInfo } from '../utils/campusFilter';",
  '',
  `/** Complete Nigerian tertiary institutions directory (${counts.total} institutions: ${counts.University} Universities, ${counts.Polytechnic} Polytechnics, ${counts.College} Colleges of Education — ${counts.Federal} Federal, ${counts.State} State, ${counts.Private} Private). */`,
  'export const NIGERIAN_UNIVERSITIES: WebsiteCampusInfo[] = [',
  ...finalList.map(
    (u) => `  { code: '${escTs(u.code)}', fullName: '${escTs(u.fullName)}', city: '${escTs(u.city)}', studentsCount: '', category: '${escTs(u.category)}', institutionType: '${escTs(u.institutionType)}', logoUrl: '${escTs(verifiedLogoMap[u.code] || '')}' },`,
  ),
  '];',
  '',
];
fs.writeFileSync(path.join(root, 'website/src/data/nigerianUniversities.ts'), websiteTsLines.join('\n'), 'utf8');

const swLines = [
  'import Foundation',
  '',
  'public struct NigerianCampusInfo: Identifiable {',
  '    public var id: String { code }',
  '    public let code: String',
  '    public let fullName: String',
  '    public let city: String',
  '    public let studentsCount: String',
  '    public let category: String',
  '    public let institutionType: String',
  '    public let logoUrl: String',
  '}',
  '',
  `/// Complete Nigerian tertiary institutions directory (${counts.total} institutions: ${counts.University} Universities, ${counts.Polytechnic} Polytechnics, ${counts.College} Colleges of Education — ${counts.Federal} Federal, ${counts.State} State, ${counts.Private} Private).`,
  'public let NIGERIAN_UNIVERSITIES: [NigerianCampusInfo] = [',
  ...finalList.map(
    (u) => `    NigerianCampusInfo(code: "${escKt(u.code)}", fullName: "${escKt(u.fullName)}", city: "${escKt(u.city)}", studentsCount: "", category: "${escKt(u.category)}", institutionType: "${escKt(u.institutionType)}", logoUrl: "${escKt(verifiedLogoMap[u.code] || '')}"),`,
  ),
  ']',
  '',
];
fs.writeFileSync(path.join(root, 'ios/Sources/KruzApp/NigerianUniversities.swift'), swLines.join('\n'), 'utf8');

console.log(JSON.stringify({ wikiParsed: wikiRows.length, wikiAdded: wikiAdded.length, polyAdded: polyAdded.length, colAdded: colAdded.length, collisionsCount: collisions.length, ...counts }, null, 2));
