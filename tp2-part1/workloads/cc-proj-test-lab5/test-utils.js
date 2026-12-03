'use strict';

/***
 * Exported functions to be used in the testing scripts.
 */
module.exports = {
  uploadImageBody,
  genNewUser,
  genNewUserReply,
  selectUser,
  selectUserSkewed,
  genNewAuction,
  genNewBid,
  genNewQuestion,
  genNewQuestionReply,
  decideToCoverBid,
  decideToReply,
  decideNextAction,
  random80,
  genThemedAuction,
  genAuctionReply,
  selectInterestedBid,
  genBidOnCurrent,
  pickSearchTerm,
  pickAuctionId,
}


// The old 'faker' package was unpublished in 2022. @faker-js/faker replaces it, and
// renamed the name.* namespace to person.*; everything else used here is unchanged.
const { fakerEN_US: Faker } = require('@faker-js/faker')
const fs = require('fs')
const path = require('path')
const { CATEGORIES, CONDITIONS, DETAILS, searchTerms } = require('./themes.js')

var images = []
var users = []
var auctions = []            // {id, category, owner} of the auctions created by create-auctions-fun.yml

// Auxiliary function to select an element from an array
Array.prototype.sample = function(){
	   return this[Math.floor(Math.random()*this.length)]
}

// Auxiliary function to select an element from an array
Array.prototype.sampleSkewed = function(){
	return this[randomSkewed(this.length)]
}

// Returns a random value, from 0 to val
function random( val){
	return Math.floor(Math.random() * val)
}

// Returns the user with the given id
function findUser( id){
	for( var u of users) {
		if( u.id === id)
			return u;
	}
	return null
}

// Returns a random value, from 0 to val
function randomSkewed( val){
	let beta = Math.pow(Math.sin(Math.random()*Math.PI/2),2)
	let beta_left = (beta < 0.5) ? 2*beta : 2*(1-beta);
	return Math.floor(beta_left * val)
}


// Loads data about images from disk
function loadData() {
	var basedir
	if( fs.existsSync( '/images')) 
		basedir = '/images'
	else
		basedir =  'images'	
	fs.readdirSync(basedir).forEach( file => {
		if( path.extname(file) === ".jpeg") {
			var img  = fs.readFileSync(basedir + "/" + file)
			images.push( img)
		}
	})
	var str;
	if( fs.existsSync('users.data')) {
		str = fs.readFileSync('users.data','utf8')
		users = JSON.parse(str)
	} 
	if( fs.existsSync('auctions.data')) {
		str = fs.readFileSync('auctions.data','utf8')
		auctions = JSON.parse(str)
	}
}

loadData();

/**
 * Sets the body to an image, when using images.
 */
function uploadImageBody(requestParams, context, ee, next) {
	requestParams.body = images.sample()
	return next()
}

/**
 * Generate data for a new user using Faker
 */
function genNewUser(context, events, done) {
	const first = `${Faker.person.firstName()}`
	const last = `${Faker.person.lastName()}`
	context.vars.id = first + "." + last
	context.vars.name = first + " " + last
	context.vars.pwd = `${Faker.internet.password()}`
	// One or two categories: most of this user's bids will go to auctions in them.
	let interest1 = CATEGORIES.sample().name
	let interest2 = CATEGORIES.sample().name
	context.vars.interests = Math.random() < 0.5 || interest2 === interest1 ? [interest1] : [interest1, interest2]
	return done()
}


/**
 * Process reply for of new users to store the id on file
 */
function genNewUserReply(requestParams, response, context, ee, next) {
	if( response.statusCode >= 200 && response.statusCode < 300 && response.body.length > 0)  {
		let u = JSON.parse( response.body)
		// The server never echoes the password back, so keep the generated one - otherwise
		// users.data ends up with empty passwords and every later login fails with 401.
		u.pwd = context.vars.pwd
		u.interests = context.vars.interests
		users.push(u)
		fs.writeFileSync('users.data', JSON.stringify(users));
	}
    return next()
}

/**
 * Select user
 */
function selectUser(context, events, done) {
	if( users.length > 0) {
		let user = users.sample()
		context.vars.user = user.id
		context.vars.pwd = user.pwd
	} else {
		delete context.vars.user
		delete context.vars.pwd
	}
	return done()
}


/**
 * Select user
 */
function selectUserSkewed(context, events, done) {
	if( users.length > 0) {
		let user = users.sampleSkewed()
		context.vars.user = user.id
		context.vars.pwd = user.pwd
	} else {
		delete context.vars.user
		delete context.vars.pwd
	}
	return done()
}

/**
 * Generate data for a new channel
 * Besides the variables for the auction, initializes the following vars:
 * numBids - number of bids to create, if batch creating 
 * numQuestions - number of questions to create, if batch creating 
 * bidValue - price for the next bid
 */
function genNewAuction(context, events, done) {
	context.vars.title = `${Faker.commerce.productName()}`
	context.vars.description = `${Faker.commerce.productDescription()}`
	// Faker.commerce.price() returns a string, so keep it a number: with a string, the '+'
	// below concatenates instead of adding and every bid just appends digits to the previous
	// one. From the third bid on those digits fall below the precision of the server's 32-bit
	// float field, the bid no longer beats the current winner, and the auction rejects it (403).
	context.vars.minimumPrice = Number(Faker.commerce.price())
	context.vars.bidValue = context.vars.minimumPrice + random(3)
	var maxBids = 5
	if( typeof context.vars.maxBids !== 'undefined')
		maxBids = context.vars.maxBids;
	var maxQuestions = 2
	if( typeof context.vars.maxQuestions !== 'undefined')
		maxQuestions = context.vars.maxQuestions;
	var d = new Date();
	// One to three hours. The backend rejects bids on auctions whose endTime has passed,
	// so the window has to outlast a whole lab session - five minutes meant that by the
	// time the workload ran, every auction from create-auctions.yml had already closed.
	d.setTime(Date.now() + 3600000 + random( 7200000));
	context.vars.endTime = d.toISOString();
	// An auction is always created open, so there is no status to send. One in five gets no
	// bids and no questions, so that not every auction ends up with activity.
	if( Math.random() > 0.2) { 
		context.vars.numBids = random( maxBids);
		context.vars.numQuestions = random( maxQuestions);
	} else {
		delete context.vars.numBids;
		delete context.vars.numQuestions;
	}
	return done()
}

/**
 * Generate data for a new bid
 */
function genNewBid(context, events, done) {
	if( typeof context.vars.bidValue == 'undefined') {
		if( typeof context.vars.minimumPrice == 'undefined') {
			context.vars.bidValue = random(100)
		} else {
			context.vars.bidValue = context.vars.minimumPrice + random(3)
		}
	}
	context.vars.value = context.vars.bidValue;
	context.vars.bidValue = context.vars.bidValue + 1 + random(3)
	return done()
}

/**
 * Generate data for a new question
 */
function genNewQuestion(context, events, done) {
	context.vars.text = `${Faker.lorem.paragraph()}`;
	return done()
}

/**
 * Generate data for a new reply
 */
function genNewQuestionReply(context, events, done) {
	delete context.vars.reply;
	if( Math.random() > 0.5) {
		if( typeof context.vars.auctionUser !== 'undefined') {
			var user = findUser( context.vars.auctionUser);
			if( user != null) {
				context.vars.auctionUserPwd = user.pwd;
				context.vars.reply = `${Faker.lorem.paragraph()}`;
			}
		}
	} 
	return done()
}


// All virtual users run in this one process, so these are shared by all of them: without them,
// two users acting at the same time would bid the same value or reply to the same question,
// and the server rejects the second one (403).
var highestBid = {}          // auction id -> highest value bid by this run
var repliedQuestions = new Set()

/**
 * Decide whether to bid on auction or not
 * assuming: user context.vars.user; auction context.vars.auction (from GET /auction/{id})
 * The server rejects (403) a bid on an auction that has ended, a bid below the minimum price,
 * and a bid that does not beat the current winner - so check all three here.
 */
function decideToCoverBid(context, events, done) {
	delete context.vars.value;
	let auction = context.vars.auction
	delete context.vars.auction          // so a failed read does not leave the previous one here
	if( typeof context.vars.user === 'undefined' || auction == null || typeof auction !== 'object')
		return done()
	// nothing closes an auction when its end time passes, so lists still return ended ones
	if( auction.status !== 'open' || new Date(auction.endTime).getTime() < Date.now() + 5000)
		return done()
	let winner = auction.winnerBid
	if( winner != null && winner.user === context.vars.user)
		return done()                     // already winning
	if( Math.random() > 0.5) {
		let current = Math.max( winner != null ? winner.value : 0, highestBid[auction.id] || 0)
		let value = current > 0 ? current + 1 + random(3) : auction.minimumPrice + random(3)
		value = Math.max( value, auction.minimumPrice)
		highestBid[auction.id] = value
		context.vars.value = value;
		context.vars.auctionId = auction.id;
	}
	return done()
}

/**
 * Decide whether to reply, and to which question
 * assuming: user context.vars.user; auction context.vars.$loopElement; questions context.vars.questionsLst
 * Only the owner of the auction can reply, and only once, so pick a question with no reply yet.
 */
function decideToReply(context, events, done) {
	delete context.vars.reply;
	delete context.vars.questionId;
	let auction = context.vars.$loopElement
	let questions = context.vars.questionsLst
	if( typeof context.vars.user !== 'undefined' && typeof auction !== 'undefined' &&
			auction.owner === context.vars.user &&
			Array.isArray(questions)) {
		let open = questions.filter( q => (q.reply === null || typeof q.reply === 'undefined') &&
				!repliedQuestions.has(q.id))
		if( open.length > 0) {
			context.vars.questionId = open.sample().id
			repliedQuestions.add(context.vars.questionId)
			context.vars.reply = `${Faker.lorem.paragraph()}`;
		}
	}
	return done()
}


/**
 * Decide next action
 * 0 -> browse popular
 * 1 -> browse recent
 */
function decideNextAction(context, events, done) {
	delete context.vars.auctionId;
	let rnd = Math.random()
	if( rnd < 0.075)
		context.vars.nextAction = 0; // browsing recent
	else if( rnd < 0.15)
		context.vars.nextAction = 1; // browsing popular
	else if( rnd < 0.225)
		context.vars.nextAction = 2; // browsing user
	else if( rnd < 0.3)
		context.vars.nextAction = 3; // create an auction
	else if( rnd < 0.8)
		context.vars.nextAction = 4; // checking auction
	else if( rnd < 0.95)
		context.vars.nextAction = 5; // do a bid
	else
		context.vars.nextAction = 6; // post a message
	if( context.vars.nextAction == 2) {
		if( Math.random() < 0.5)
			context.vars.user2 = context.vars.user
		else {
			let user = users.sample()
			context.vars.user2 = user.id
		}
	}
	if( context.vars.nextAction == 3) {
		themedAuction(context.vars)
		context.vars.bidValue = context.vars.minimumPrice + random(3)
	}
	if( context.vars.nextAction >= 4) {
		let r = random(3)
		var auct = null
		if( r == 2 && typeof context.vars.auctionsLst == 'undefined')
			r = 1;
		if( r == 2)
  			auct = context.vars.auctionsLst.sample();
		else if( r == 1)
  			auct = context.vars.recentLst.sample();
		else if( r == 0)
  			auct = context.vars.popularLst.sample();
		if( auct == null) {
			return decideNextAction(context,events,done);
		}
		context.vars.auctionId = auct.id
		context.vars.imageId = auct.imageId
	}
	if( context.vars.nextAction == 6)   // 6 is "post a message" - 5 is the bid, which has no text
		context.vars.text = `${Faker.lorem.paragraph()}`;

	return done()
}


/**
 * Return true with probability 80%
 */
function random80(context, next) {
  const continueLooping = Math.random() < 0.8
  return next(continueLooping);
}


/**
 * Fills title, description, category, minimumPrice and endTime of a new auction from one of
 * the categories in themes.js.
 */
/** A copy of the array, in random order. */
function shuffled(arr) {
	let a = arr.slice()
	for (let i = a.length - 1; i > 0; i--) {
		let j = Math.floor(Math.random() * (i + 1))
		let t = a[i]; a[i] = a[j]; a[j] = t
	}
	return a
}

function themedAuction(vars) {
	let cat = CATEGORIES.sample()
	let noun = cat.nouns.sample()
	let adjective = cat.adjectives.sample()
	vars.category = cat.name
	vars.title = adjective + " " + noun
	// A long description, as in a real marketplace: three sentences of the category, then
	// sentences of any listing until a length chosen between 1,000 and 2,950 characters.
	let item = noun.toLowerCase()
	let withItem = text => text.replace(/\{noun\}/g, item)
	let parts = shuffled(cat.sentences).slice(0, 3).map(withItem)
	let target = 1000 + random(1950)
	let length = parts.join(" ").length
	for (let d of shuffled(DETAILS).map(withItem)) {
		if (length >= target)
			break
		if (length + d.length + 1 > 2950)   // room for the condition and the age
			continue
		parts.push(d)
		length += d.length + 1
	}
	let years = 1 + random(12)
	vars.description = parts.join(" ")
			+ " " + CONDITIONS.sample() + " Owned for " + years + (years == 1 ? " year." : " years.")
	vars.minimumPrice = 5 + random(200)
	// Two to thirty days: nothing closes an auction, and the related auctions of lab 6 only
	// recommend auctions that are still open, so they must outlast the project.
	vars.endTime = new Date(Date.now() + 2 * 86400000 + random(28 * 86400000)).toISOString()
}

/**
 * Generate data for a new auction, from the categories in themes.js.
 */
function genThemedAuction(context, events, done) {
	themedAuction(context.vars)
	var maxQuestions = 2
	if( typeof context.vars.maxQuestions !== 'undefined')
		maxQuestions = context.vars.maxQuestions;
	// One in five gets no questions.
	if( Math.random() > 0.2)
		context.vars.numQuestions = random( maxQuestions);
	else
		delete context.vars.numQuestions;
	return done()
}

/**
 * Stores the id, category and owner of a new auction in auctions.data, for create-bids-fun.yml
 * and related-fun.yml.
 */
function genAuctionReply(requestParams, response, context, ee, next) {
	if( response.statusCode >= 200 && response.statusCode < 300 && response.body.length > 0)  {
		let a = JSON.parse( response.body)
		auctions.push({ id: a.id, category: context.vars.category, owner: a.owner || context.vars.user })
		fs.writeFileSync('auctions.data', JSON.stringify(auctions));
	}
	return next()
}

/**
 * Selects a user and an auction for that user to bid on: nine times in ten an auction in one
 * of the user's interests, otherwise any auction - never one the user owns.
 */
function selectInterestedBid(context, events, done) {
	delete context.vars.auctionId
	delete context.vars.user
	delete context.vars.pwd
	if( users.length == 0 || auctions.length == 0)
		return done()
	for( let tries = 0; tries < 10; tries++) {
		let user = users.sample()
		let interests = user.interests || []
		let mine = auctions.filter( a => a.owner !== user.id && interests.includes(a.category))
		let others = auctions.filter( a => a.owner !== user.id)
		let pool = Math.random() < 0.9 && mine.length > 0 ? mine : others
		if( pool.length > 0) {
			context.vars.user = user.id
			context.vars.pwd = user.pwd
			context.vars.auctionId = pool.sample().id
			return done()
		}
	}
	return done()
}

/**
 * Sets value to a bid that beats the current winner of context.vars.auction (read with GET
 * /auction/{id}), or the minimum price if there is none. No value if the auction is not open
 * or about to end: the server would reject the bid (403).
 */
function genBidOnCurrent(context, events, done) {
	delete context.vars.value
	let auction = context.vars.auction
	delete context.vars.auction
	if( auction == null || typeof auction !== 'object')
		return done()
	if( auction.status !== 'open' || new Date(auction.endTime).getTime() < Date.now() + 5000)
		return done()
	let winner = auction.winnerBid
	let current = Math.max( winner != null ? winner.value : 0, highestBid[auction.id] || 0)
	let value = (current > 0 ? current : auction.minimumPrice) + 1 + random(3)
	highestBid[auction.id] = value
	context.vars.value = value
	return done()
}

/**
 * Sets searchTerm to a word that occurs in the titles of the generated auctions.
 */
function pickSearchTerm(context, events, done) {
	context.vars.searchTerm = searchTerms().sample()
	return done()
}

/**
 * Sets auctionId to one of the auctions in auctions.data.
 */
function pickAuctionId(context, events, done) {
	if( auctions.length > 0)
		context.vars.auctionId = auctions.sample().id
	else
		delete context.vars.auctionId
	return done()
}
