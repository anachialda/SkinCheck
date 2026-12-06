// Tokens: after login the app receives a token and sends it with every request,
// in the header "Authorization: Bearer <token>".
// requireAuth checks the token and tells the route who is asking (req.userId).
const jwt = require('jsonwebtoken');

const SECRET = process.env.JWT_SECRET;
if (!SECRET) throw new Error('JWT_SECRET is missing in .env');

// Creates the token given to the app after register / login
function signToken(userId) {
  return jwt.sign({ sub: String(userId) }, SECRET, { expiresIn: '30d' });
}

// Put it in front of every route that needs a logged-in user:
// router.get('/', requireAuth, async (req, res) => { ... req.userId ... })
function requireAuth(req, res, next) {
  const [scheme, token] = (req.get('Authorization') || '').split(' ');
  if (scheme !== 'Bearer' || !token) {
    return res.status(401).json({ error: 'not_logged_in' });
  }
  try {
    req.userId = Number(jwt.verify(token, SECRET).sub);
    next();
  } catch {
    res.status(401).json({ error: 'invalid_token' });
  }
}

module.exports = { signToken, requireAuth };