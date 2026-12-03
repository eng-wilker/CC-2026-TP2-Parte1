'use strict';

/***
 * The categories the generated auctions belong to. Each user is interested in one or two of
 * them and bids mostly on auctions in those, so that "users who bid on this also bid on..."
 * means something, and a search like "something to sit on" has a right answer.
 * In the sentences, {noun} is replaced by the item's noun.
 */
const CATEGORIES = [
	{
		name: 'furniture',
		nouns: ['Chair', 'Sofa', 'Armchair', 'Stool', 'Bench', 'Table', 'Desk', 'Bookcase', 'Wardrobe', 'Bed'],
		adjectives: ['Oak', 'Pine', 'Walnut', 'Leather', 'Velvet', 'Vintage', 'Modern', 'Rustic', 'Folding', 'Upholstered'],
		sentences: [
			'A {noun} that will make your living room more comfortable.',
			'Solid {noun}, sturdy enough for daily use at home.',
			'Comfortable {noun} with a classic look that fits any room.',
			'This {noun} was part of our dining room for years.',
			'Restored {noun}, sanded and varnished by hand.',
			'Perfect {noun} for a small flat or a home office.',
		],
	},
	{
		name: 'books',
		nouns: ['Novel', 'Cookbook', 'Atlas', 'Dictionary', 'Encyclopedia', 'Comic', 'Biography', 'Poetry Collection', 'Textbook', 'Guidebook'],
		adjectives: ['Signed', 'Hardcover', 'Paperback', 'Illustrated', 'First Edition', 'Rare', 'Annotated', 'Classic', 'Antique', 'Collector'],
		sentences: [
			'A {noun} to read on a long holiday or a quiet evening.',
			'This {noun} has every page intact and a clean cover.',
			'A well-loved {noun} from a private library.',
			'Great {noun} for a student or a curious reader.',
			'The {noun} comes with its original dust jacket.',
			'An engaging {noun} that is hard to put down.',
		],
	},
	{
		name: 'cameras',
		nouns: ['Camera', 'Lens', 'Tripod', 'Flash', 'Camcorder', 'Light Meter', 'Film Camera', 'Drone', 'Camera Bag', 'Zoom Lens'],
		adjectives: ['Digital', 'Mirrorless', 'Analog', 'Professional', 'Compact', 'Wide Angle', 'Telephoto', 'Waterproof', 'Instant', 'Rangefinder'],
		sentences: [
			'A {noun} for taking sharp photographs of landscapes and portraits.',
			'This {noun} shoots beautiful pictures even in low light.',
			'Reliable {noun} for photography trips and weddings.',
			'The {noun} was always kept in a padded case.',
			'Ideal {noun} for anyone learning photography.',
			'A {noun} that captures every detail of your travels.',
		],
	},
	{
		name: 'bicycles',
		nouns: ['Bicycle', 'Mountain Bike', 'Road Bike', 'Helmet', 'Saddle', 'Bike Lock', 'Wheel', 'Pedals', 'Bike Rack', 'Tandem'],
		adjectives: ['Carbon', 'Aluminium', 'Steel', 'Electric', 'Racing', 'Touring', 'Folding', 'Lightweight', 'Gravel', 'Urban'],
		sentences: [
			'A {noun} for commuting to work or riding on weekends.',
			'This {noun} has been serviced and is ready to ride.',
			'Light {noun} that makes long rides on hills easier.',
			'The {noun} was used on a few cycling trips only.',
			'A {noun} for anyone who wants to get around town on two wheels.',
			'Fast {noun} with smooth gears and new brakes.',
		],
	},
	{
		name: 'instruments',
		nouns: ['Guitar', 'Piano', 'Violin', 'Drum Kit', 'Trumpet', 'Flute', 'Saxophone', 'Keyboard', 'Ukulele', 'Cello'],
		adjectives: ['Acoustic', 'Electric', 'Classical', 'Student', 'Concert', 'Handmade', 'Jazz', 'Vintage', 'Digital', 'Bass'],
		sentences: [
			'A {noun} with a warm sound, ready to make music.',
			'This {noun} was played in a small band for a few years.',
			'Well-tuned {noun} for practising songs at home.',
			'The {noun} comes with a case and spare strings or reeds.',
			'Great {noun} for a beginner who wants to learn to play.',
			'A {noun} that sounds wonderful on stage and in the studio.',
		],
	},
	{
		name: 'kitchen',
		nouns: ['Frying Pan', 'Saucepan', 'Knife Set', 'Blender', 'Toaster', 'Coffee Machine', 'Kettle', 'Mixer', 'Dutch Oven', 'Wok'],
		adjectives: ['Stainless', 'Cast Iron', 'Copper', 'Ceramic', 'Non-Stick', 'Professional', 'Compact', 'Enamelled', 'Electric', 'Chef'],
		sentences: [
			'A {noun} for cooking dinner for the whole family.',
			'This {noun} heats evenly and is easy to clean.',
			'Reliable {noun} from a restaurant kitchen.',
			'The {noun} makes breakfast quick in the morning.',
			'A {noun} every home cook will enjoy using.',
			'Barely used {noun}, still in its original box.',
		],
	},
	{
		name: 'toys',
		nouns: ['Teddy Bear', 'Doll', 'Puzzle', 'Board Game', 'Train Set', 'Building Blocks', 'Kite', 'Rocking Horse', 'Toy Car', 'Dollhouse'],
		adjectives: ['Wooden', 'Plush', 'Educational', 'Colourful', 'Vintage', 'Musical', 'Remote Control', 'Handmade', 'Giant', 'Miniature'],
		sentences: [
			'A {noun} that makes a lovely gift for a small child.',
			'This {noun} kept our kids busy for hours.',
			'Safe {noun} for children aged three and up.',
			'The {noun} is complete, with every piece in the box.',
			'A {noun} for a birthday present or a rainy afternoon.',
			'Fun {noun} the whole family can play with.',
		],
	},
	{
		name: 'garden',
		nouns: ['Lawn Mower', 'Shovel', 'Rake', 'Wheelbarrow', 'Hose', 'Planter', 'Greenhouse', 'Hedge Trimmer', 'Watering Can', 'Garden Bench'],
		adjectives: ['Cordless', 'Galvanised', 'Terracotta', 'Heavy Duty', 'Ergonomic', 'Petrol', 'Wooden', 'Expandable', 'Raised', 'Weatherproof'],
		sentences: [
			'A {noun} for growing vegetables and flowers outside.',
			'This {noun} keeps the garden tidy all summer.',
			'Sturdy {noun} for working in the yard and the allotment.',
			'The {noun} spent only one season outdoors.',
			'A {noun} every gardener needs in the shed.',
			'Handy {noun} for planting, digging and weeding.',
		],
	},
]

const CONDITIONS = ['Like new.', 'In good condition.', 'Some signs of use.', 'Well looked after.', 'Minor scratches.', 'Never used.']

/***
 * Sentences of any listing, whatever the item: what makes a description long, as in a real
 * marketplace. {noun} is replaced by the item's noun, as in the sentences of a category.
 */
const DETAILS = [
	'I am selling the {noun} because we are moving to a smaller flat and there is simply no room for it in the new place.',
	'It was bought new from a local shop a few years ago and has been used carefully ever since, always by the same owner.',
	'Everything works as it should, and I have tested it again this week before writing this listing, so there are no surprises.',
	'There is some light wear that you would expect from normal use, but nothing that affects how the {noun} works or looks from a distance.',
	'It comes from a smoke-free home with no pets, and it has been kept indoors, away from damp and direct sunlight.',
	'The original box is long gone, but I will wrap it well with bubble wrap and cardboard so that it travels safely.',
	'Collection is possible on weekday evenings and at weekends; please send a message first so that someone is at home.',
	'I can also post it anywhere in the country with a tracked courier, at cost, once the auction has ended and payment has cleared.',
	'Payment by bank transfer is preferred, and the item will be sent or handed over as soon as the money arrives in the account.',
	'Please look carefully at all the photos, because they are part of the description and show the real condition better than words.',
	'If you have any question about the {noun}, its size or its history, ask it below and I will answer as quickly as I can.',
	'The measurements are in the photos; please check that it fits where you want to put it before you bid, as returns are not accepted.',
	'It has been cleaned thoroughly and is ready to use straight away, with no assembly or extra parts needed.',
	'This is a private sale, so the usual rights of a shop purchase do not apply, but I describe everything as honestly as I can.',
	'A receipt from the original purchase is included, together with the manual and a few spare parts that came with it.',
	'I have sold many items on this site over the years and all my buyers have left positive feedback, which you are welcome to read.',
	'It would make a lovely present for a friend or a family member, and it is in a condition that nobody would guess it is second hand.',
	'Combined postage is available if you win more than one of my auctions this week, so do have a look at my other items too.',
	'The reserve is low on purpose: I would rather see the {noun} go to someone who will use it than keep it in storage for another year.',
	'Bidders with no feedback should send a message before bidding, so that we can agree on the details of payment and delivery.',
	'It is suitable for beginners and for people with more experience alike, and it has never given us any trouble in daily use.',
	'Our family has enjoyed it a lot, but the children have grown up and the time has come to let somebody else enjoy it too.',
	'The colour is slightly darker than in the photos, which were taken in daylight by the window to show every detail clearly.',
	'Small marks on one side are visible only up close and could probably be removed with a little polish and some patience.',
	'I bought it for a project that never quite happened, so it has spent most of its life in a cupboard, waiting for a new owner.',
	'Friends who saw it always asked where we found it, and it was a talking point every time we had guests over for dinner.',
	'It is heavier than it looks, so if you collect it in person, bring someone to help you carry it down the stairs to the car.',
	'The {noun} was serviced last spring by a professional, and the bill for that service is included with the other papers.',
	'Similar ones sell new for much more, and this one has many years of use left in it if it is treated with a little care.',
	'I am happy to show it working over a video call before the end of the auction if that helps you decide whether to bid.',
	'Some of the accessories shown in the photos are not included, so please read this description to the end before bidding.',
	'Prices on this site go up quickly near the end of an auction, so place your highest bid early rather than at the last second.',
	'We tried to sell it locally first, but nobody nearby was interested, which is why it is now listed here for a wider audience.',
	'Thank you for looking at this listing; good luck with your bid, and I hope the {noun} brings you as much joy as it brought us.',
]

/** The single words of every noun, in lower case: what a workload searches for. */
function searchTerms() {
	return [...new Set(CATEGORIES.flatMap(c => c.nouns.flatMap(n => n.toLowerCase().split(' '))))]
}

module.exports = { CATEGORIES, CONDITIONS, DETAILS, searchTerms }
