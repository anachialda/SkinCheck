function positiveId(value) {
  if (typeof value !== 'string' || !/^[1-9][0-9]*$/.test(value)) return null;
  const id = Number(value);
  return id <= 2147483647 ? id : null;
}

function productKey(value) {
  if (typeof value !== 'string' || value.length > 300) return null;
  const key = value.trim().toLowerCase();
  if (!key || !/^[a-z0-9]+(?: [a-z0-9]+)*$/.test(key)) return null;
  if (/^[0-9]{12}$/.test(key)) return '0' + key;
  if (/^0[0-9]{13}$/.test(key)) return key.slice(1);
  return key;
}

module.exports = { positiveId, productKey };
