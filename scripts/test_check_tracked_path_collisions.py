import unittest

from check_tracked_path_collisions import collisions


class CollisionTests(unittest.TestCase):
    def test_files_and_directories(self):
        self.assertEqual(collisions(['a/X.png', 'a/x.png']), [['a/X.png', 'a/x.png']])
        self.assertIn(['Foo', 'foo'], collisions(['Foo/a', 'foo/b']))

    def test_unicode_and_non_colliding_paths(self):
        self.assertTrue(collisions(['café/a', 'cafe\u0301/b']))
        self.assertEqual(collisions(['gainmap-676d4150.png', 'gainmap-674d4150.png']), [])


if __name__ == '__main__':
    unittest.main()
