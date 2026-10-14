/**
 * Fictional sample data for the frontend prototype.
 * Later, these records will be loaded from our Spring Boot backend.
 */

export const demoWorkers = [
  {
    "id": 1,
    "name": "Rahul Sharma",
    "ini": "RS",
    "avatar": "a1",
    "category": "Plumbing",
    "skills": [
      "Tap repair",
      "Pipe fitting",
      "Leak fixing"
    ],
    "dist": 2.4,
    "price": 450,
    "rate": "visit",
    "rating": 4.8,
    "reviews": 36,
    "exp": 5,
    "verified": true,
    "newcomer": false,
    "desc": "Repairs household taps, pipes and bathroom fittings. Flexible morning appointments.",
    "available": true
  },
  {
    "id": 2,
    "name": "Sameer Shaikh",
    "ini": "SS",
    "avatar": "a2",
    "category": "Electrical",
    "skills": [
      "Switch repair",
      "Wiring",
      "Fans"
    ],
    "dist": 3.2,
    "price": 400,
    "rate": "visit",
    "rating": 4.7,
    "reviews": 27,
    "exp": 4,
    "verified": true,
    "newcomer": false,
    "desc": "Home electrical maintenance, switches, outlets and fan installations.",
    "available": true
  },
  {
    "id": 3,
    "name": "Priya Jadhav",
    "ini": "PJ",
    "avatar": "a3",
    "category": "Cleaning",
    "skills": [
      "Deep cleaning",
      "Kitchen cleaning",
      "Office"
    ],
    "dist": 1.8,
    "price": 650,
    "rate": "visit",
    "rating": 4.9,
    "reviews": 22,
    "exp": 3,
    "verified": true,
    "newcomer": false,
    "desc": "Careful home and office cleaning services with flexible weekly schedules.",
    "available": true
  },
  {
    "id": 4,
    "name": "Rohan More",
    "ini": "RM",
    "avatar": "a4",
    "category": "Plumbing",
    "skills": [
      "Tap repair",
      "General plumbing"
    ],
    "dist": 4.1,
    "price": 300,
    "rate": "visit",
    "rating": null,
    "reviews": 0,
    "exp": 0,
    "verified": true,
    "newcomer": true,
    "desc": "New to WorkMitra. Skills reviewed; building first customer reviews.",
    "available": true
  },
  {
    "id": 5,
    "name": "Santosh Pawar",
    "ini": "SP",
    "avatar": "a5",
    "category": "Harvesting",
    "skills": [
      "Harvesting",
      "Field work",
      "Team coordination"
    ],
    "dist": 5.8,
    "price": 600,
    "rate": "day",
    "rating": 4.6,
    "reviews": 18,
    "exp": 7,
    "verified": true,
    "newcomer": false,
    "desc": "Experienced in crop harvesting and seasonal farm work.",
    "available": true
  },
  {
    "id": 6,
    "name": "Meera Deshmukh",
    "ini": "MD",
    "avatar": "a3",
    "category": "Painting",
    "skills": [
      "Interior painting",
      "Wall prep"
    ],
    "dist": 6.4,
    "price": 850,
    "rate": "day",
    "rating": 4.7,
    "reviews": 11,
    "exp": 3,
    "verified": true,
    "newcomer": false,
    "desc": "Interior painting, repainting and wall finishing for homes.",
    "available": true
  },
  {
    "id": 7,
    "name": "Vikas Patil",
    "ini": "VP",
    "avatar": "a1",
    "category": "Sowing",
    "skills": [
      "Sowing",
      "Field preparation"
    ],
    "dist": 7.5,
    "price": 550,
    "rate": "day",
    "rating": null,
    "reviews": 0,
    "exp": 0,
    "verified": false,
    "newcomer": true,
    "desc": "New agricultural worker; profile verification is still pending.",
    "available": true
  },
  {
    "id": 8,
    "name": "Nilesh Kadam",
    "ini": "NK",
    "avatar": "a2",
    "category": "Repair",
    "skills": [
      "Home maintenance",
      "Door repair"
    ],
    "dist": 3.7,
    "price": 450,
    "rate": "visit",
    "rating": 4.5,
    "reviews": 13,
    "exp": 6,
    "verified": true,
    "newcomer": false,
    "desc": "General household maintenance and everyday repairs.",
    "available": true
  },
  {
    "id": 9,
    "name": "Aarti Shinde",
    "ini": "AS",
    "avatar": "a4",
    "category": "Weeding",
    "skills": [
      "Weeding",
      "Farm maintenance"
    ],
    "dist": 4.9,
    "price": 500,
    "rate": "day",
    "rating": 4.8,
    "reviews": 9,
    "exp": 4,
    "verified": true,
    "newcomer": false,
    "desc": "Seasonal weeding and crop field maintenance work.",
    "available": true
  }
];

export const serviceCategories = [
  {
    "name": "Plumbing",
    "icon": "🚰",
    "description": "Leaks, taps, pipes & repairs"
  },
  {
    "name": "Electrical",
    "icon": "⚡",
    "description": "Wiring, fans & switch repairs"
  },
  {
    "name": "Cleaning",
    "icon": "🧹",
    "description": "Home, kitchen & office cleaning"
  },
  {
    "name": "Painting",
    "icon": "🎨",
    "description": "Walls, repainting & finishing"
  },
  {
    "name": "Repair",
    "icon": "🔧",
    "description": "General household repairs"
  },
  {
    "name": "Harvesting",
    "icon": "🌾",
    "description": "Harvesting & seasonal field work"
  },
  {
    "name": "Sowing",
    "icon": "🌱",
    "description": "Planting, sowing & field preparation"
  },
  {
    "name": "Weeding",
    "icon": "🌿",
    "description": "Farm upkeep & weeding"
  }
];

export const sampleBookings = [
  {
    "id": 1001,
    "name": "Rahul Sharma",
    "job": "Bathroom tap repair",
    "date": "Tomorrow · 10:00 AM",
    "status": "Confirmed",
    "progress": 2
  },
  {
    "id": 1002,
    "name": "Santosh Pawar",
    "job": "Farm harvesting (3 workers requested)",
    "date": "Saturday · 8:00 AM",
    "status": "Awaiting worker response",
    "progress": 1
  }
];

export const sampleRequests = [
  {
    "id": 1,
    "customer": "Neha Kulkarni",
    "job": "Repair leaking kitchen pipe",
    "time": "Tomorrow · 10:00 AM",
    "distance": "2.5 km",
    "status": "Pending"
  },
  {
    "id": 2,
    "customer": "Akash Desai",
    "job": "Fix bathroom tap",
    "time": "Friday · 2:00 PM",
    "distance": "3.1 km",
    "status": "Pending"
  }
];

export const sampleVerification = [
  {
    "id": 1,
    "name": "Nikita Joshi",
    "ini": "NJ",
    "job": "Cleaning",
    "area": "Kothrud, Pune",
    "status": "Pending"
  },
  {
    "id": 2,
    "name": "Raj Mane",
    "ini": "RM",
    "job": "Electrical",
    "area": "Hadapsar, Pune",
    "status": "Pending"
  },
  {
    "id": 3,
    "name": "Asha Pawar",
    "ini": "AP",
    "job": "Weeding",
    "area": "Wagholi, Pune",
    "status": "Pending"
  }
];
