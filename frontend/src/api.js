// The Java API owns validation, eligibility, ranking, imports, and drive logic.
let pending = 0;
const listeners = new Set();
export const subscribeBusy = listener => { listeners.add(listener); return () => listeners.delete(listener); };
export const getBusy = () => pending;
function updateBusy(change) { pending += change; listeners.forEach(listener => listener()); }

export async function api(method, path, values = {}, signal) {
  const params = new URLSearchParams(values);
  updateBusy(1);
  try {
    let response;
    try {
      response = await fetch(method === 'GET' ? path + '?' + params : path, {
        method, signal,
        ...(method === 'POST' ? { headers: { 'X-PlaceWise': '1' }, body: params } : {}),
      });
    } catch (error) {
      if (error.name === 'AbortError') throw error;
      throw new Error('Cannot reach the PlaceWise server. Is it still running in the terminal?');
    }
    const answer = await response.json();
    if (!response.ok) {
      const error = new Error(answer.error || 'The request could not be completed.');
      error.problems = answer.problems || [];
      throw error;
    }
    return answer;
  } finally { updateBusy(-1); }
}

export const getStudents = (signal, values = {}) => api('GET', '/api/students', values, signal).then(answer => answer.students);
export const getCompanies = signal => api('GET', '/api/companies', {}, signal).then(answer => answer.companies);
export const getDirectory = signal => Promise.all([getStudents(signal), getCompanies(signal)]).then(([students, companies]) => ({ students, companies }));
export async function importSamples() {
  const students = await api('POST', '/api/import/sample', { sample: 'students' });
  const companies = await api('POST', '/api/import/sample', { sample: 'companies' });
  return 'Students: ' + students.message + '. Companies: ' + companies.message + '.';
}
export const plural = (count, one, many = one + 's') => count + ' ' + (count === 1 ? one : many);
export const decimal = number => Number(number).toFixed(2);
export const initials = name => { const words = String(name).trim().split(/\s+/); return (words.length > 1 ? words[0][0] + words[1][0] : words[0].slice(0, 2)).toUpperCase(); };
